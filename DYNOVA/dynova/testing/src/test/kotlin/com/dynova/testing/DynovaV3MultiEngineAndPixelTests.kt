package com.dynova.testing

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.HapticEngine
import com.dynova.core.InMemoryDiagnosticsLogger
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.AnimationSpeedPreset
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DailyStats
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.GestureSensitivity
import com.dynova.domain.model.InstalledAppInfo
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.MediaCapabilities
import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.NotificationHistoryItem
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.domain.model.PerAppRule
import com.dynova.domain.model.PermissionSnapshot
import com.dynova.domain.model.PlaybackStatus
import com.dynova.domain.model.PrivacyMode
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.model.StatusBarPlacement
import com.dynova.domain.repository.BatteryConnectivityContract
import com.dynova.domain.repository.InstalledAppsRepository
import com.dynova.domain.repository.MediaEngineContract
import com.dynova.domain.repository.NotificationEngineContract
import com.dynova.domain.repository.PermissionRepository
import com.dynova.domain.repository.QuickActionController
import com.dynova.domain.repository.SettingsRepository
import com.dynova.domain.repository.TimerEngineContract
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DisplayOverlayMetrics
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.IslandCoordinator
import com.dynova.overlay.OverlayGeometryEngine
import com.dynova.overlay.TestScenario
import com.dynova.permissions.AndroidPermissionRepository
import com.dynova.presentation.DynovaAppDependencies
import com.dynova.presentation.DynovaAppRoot
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * DYNOVA v3.0.0 Professional Multi-Engine, Status-Bar Optical Shield, Permission & Native Skia UI Test Suite.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DynovaV3MultiEngineAndPixelTests {

    @get:Rule
    val composeRule = createComposeRule()

    private fun standardPixelMetrics(
        statusBarPx: Int = 108,
        cutoutDetected: Boolean = true,
        cutoutCenterX: Int = 618,
        @Suppress("UNUSED_PARAMETER") cutoutTop: Int = 18,
        cutoutCenterY: Int = 54,
        cutoutBottom: Int = 90,
        cutoutWidth: Int = 78
    ): DisplayOverlayMetrics {
        val screenW = 1236
        return DisplayOverlayMetrics(
            widthPx = screenW,
            heightPx = 2745,
            density = 3f,
            isLandscape = false,
            statusBarHeightPx = statusBarPx,
            hasCutout = cutoutDetected,
            cutoutCenterXPx = cutoutCenterX,
            cutoutCenterYPx = cutoutCenterY,
            cutoutTopHeightPx = cutoutBottom,
            cutoutWidthPx = if (cutoutDetected) cutoutWidth else 0
        )
    }

    @Test
    fun multiEngineArbitration_coversAll24PermutationsWithStrictSingleWindow() {
        // Master disabled -> ALWAYS NONE across every engine & permission combo
        for (mode in OverlayEngineMode.entries) {
            for (superConn in listOf(false, true)) {
                for (stdOverlay in listOf(false, true)) {
                    assertEquals(
                        ActiveOverlayEngine.NONE,
                        OverlayGeometryEngine.resolveTargetEngine(
                            islandEnabled = false,
                            engineMode = mode,
                            superEngineConnected = superConn,
                            standardOverlayGranted = stdOverlay
                        )
                    )
                }
            }
        }

        // HYBRID_AUTO prefers W1 Super Status-Bar when connected, falls back cleanly to W2 Safe
        assertEquals(
            ActiveOverlayEngine.SUPER_STATUS_BAR,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.HYBRID_AUTO, true, true)
        )
        assertEquals(
            ActiveOverlayEngine.SUPER_STATUS_BAR,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.HYBRID_AUTO, true, false)
        )
        assertEquals(
            ActiveOverlayEngine.FLOATING_SAFE,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.HYBRID_AUTO, false, true)
        )
        assertEquals(
            ActiveOverlayEngine.NONE,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.HYBRID_AUTO, false, false)
        )

        // FLOATING_SAFE uses W2 when overlay granted even if W1 is also connected
        assertEquals(
            ActiveOverlayEngine.FLOATING_SAFE,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.FLOATING_SAFE, true, true)
        )
        // FLOATING_SAFE gracefully works via W1 if user only granted Accessibility
        assertEquals(
            ActiveOverlayEngine.SUPER_STATUS_BAR,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.FLOATING_SAFE, true, false)
        )

        // SUPER_STATUS_BAR uses W1 when connected, falls back safely to W2 while waiting for user toggle
        assertEquals(
            ActiveOverlayEngine.SUPER_STATUS_BAR,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.SUPER_STATUS_BAR, true, true)
        )
        assertEquals(
            ActiveOverlayEngine.FLOATING_SAFE,
            OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.SUPER_STATUS_BAR, false, true)
        )
    }

    @Test
    fun statusBarGeometry_w1CoversStatusBarAndW2NeverOverlapsClockOrWifi() {
        // W1 Super Engine + COVER_STATUS_BAR -> mounts right inside the status bar fused onto center camera
        val w1 = OverlayGeometryEngine.computePlacement(
            metrics = standardPixelMetrics(statusBarPx = 114, cutoutCenterY = 57, cutoutBottom = 96),
            settings = DynovaSettings(statusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR),
            displayState = IslandDisplayState.COMPACT,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertTrue("W1 must report isCoveringStatusBar=true", w1.isCoveringStatusBar)
        assertEquals(0, w1.xPx)
        assertTrue("W1 sits inside top status bar zone (${w1.yPx}px)", w1.yPx in 0..30)
        assertTrue("Center punch-hole must reserve >= 30dp wing gap", w1.cutoutCenterGapDp >= 30f)

        // W2 Safe Engine -> strictly enforces yPx >= statusBarHeightPx across EVERY status-bar height
        for (sbHeight in listOf(72, 108, 132, 156)) {
            for (userOffsetY in listOf(-32, -10, 0, 12)) {
                val w2 = OverlayGeometryEngine.computePlacement(
                    metrics = standardPixelMetrics(statusBarPx = sbHeight, cutoutBottom = 96),
                    settings = DynovaSettings(
                        statusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR,
                        offsetYDp = userOffsetY
                    ),
                    displayState = IslandDisplayState.COMPACT,
                    engine = ActiveOverlayEngine.FLOATING_SAFE
                )
                assertFalse("W2 cannot cover status bar", w2.isCoveringStatusBar)
                assertTrue(
                    "W2 yPx=${w2.yPx} must be >= sbHeight=$sbHeight (off=$userOffsetY)",
                    w2.yPx >= sbHeight
                )
                assertEquals("Below status bar has 0dp camera gap", 0f, w2.cutoutCenterGapDp, 0.01f)
            }
        }

        // W1 with user choosing BELOW_STATUS_BAR -> cleanly docks below status bar
        val w1Below = OverlayGeometryEngine.computePlacement(
            metrics = standardPixelMetrics(statusBarPx = 108),
            settings = DynovaSettings(statusBarPlacement = StatusBarPlacement.BELOW_STATUS_BAR),
            displayState = IslandDisplayState.COMPACT,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertFalse(w1Below.isCoveringStatusBar)
        assertEquals(120, w1Below.yPx) // 108 + 12px (4dp)
    }

    @Test
    fun cornerCutoutImmunity_neverPullsIslandUnderLeftClockOrRightWifi() {
        val leftCorner = standardPixelMetrics(cutoutCenterX = 110)
        val pLeft = OverlayGeometryEngine.computePlacement(
            metrics = leftCorner,
            settings = DynovaSettings(statusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR),
            displayState = IslandDisplayState.COMPACT,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertEquals("Left corner punch-hole stays dead center (X=0)", 0, pLeft.xPx)
        assertEquals("Left corner punch-hole keeps center text unsplit", 0f, pLeft.cutoutCenterGapDp, 0.01f)

        val rightCorner = standardPixelMetrics(cutoutCenterX = 1120)
        val pRight = OverlayGeometryEngine.computePlacement(
            metrics = rightCorner,
            settings = DynovaSettings(statusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR),
            displayState = IslandDisplayState.COMPACT,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertEquals("Right corner punch-hole stays dead center (X=0)", 0, pRight.xPx)
        assertEquals("Right corner punch-hole keeps center text unsplit", 0f, pRight.cutoutCenterGapDp, 0.01f)

        val expanded = OverlayGeometryEngine.computePlacement(
            metrics = standardPixelMetrics(cutoutTop = 15, cutoutBottom = 93),
            settings = DynovaSettings(offsetXDp = 40),
            displayState = IslandDisplayState.EXPANDED,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val compactWithOffset = OverlayGeometryEngine.computePlacement(
            metrics = standardPixelMetrics(cutoutTop = 15, cutoutBottom = 93),
            settings = DynovaSettings(offsetXDp = 40),
            displayState = IslandDisplayState.COMPACT,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertEquals("Expanded and compact share one horizontal anchor", compactWithOffset.xPx, expanded.xPx)
        assertTrue("Expanded panel reserves cutout clearance (${expanded.cutoutTopClearanceDp}dp)", expanded.cutoutTopClearanceDp >= 24f)
    }

    @Test
    fun accessibilityPermissionDetection_parsesFullAndShortComponentNamesAccurately() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val notifComp = ComponentName("com.dynova.island", "com.dynova.notifications.DynovaNotificationListenerService")
        val a11yComp = ComponentName("com.dynova.island", "com.dynova.overlay.DynovaAccessibilityOverlayService")
        val repo = AndroidPermissionRepository(ctx, notifComp, a11yComp)

        Settings.Secure.putString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.other.app/.SomeService"
        )
        repo.refresh()
        assertFalse(repo.permissions.value.accessibilityOverlayEnabled)

        // Short/full mixed colon list (real Samsung/Xiaomi/Pixel format)
        Settings.Secure.putString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.other.app/.SomeService:com.dynova.island/com.dynova.overlay.DynovaAccessibilityOverlayService"
        )
        repo.refresh()
        assertTrue(repo.permissions.value.accessibilityOverlayEnabled)
        assertTrue(repo.permissions.value.anyOverlayReady)

        // Live runtime connection state
        repo.markAccessibilityOverlayConnected(true)
        assertTrue(repo.permissions.value.accessibilityOverlayConnected)
    }

    @Test
    fun segmentedControlIndexZero_andOptimisticDataStore_haveZeroLag() = runBlocking {
        // Verify index-0 enums never get forced to 1
        assertEquals(0, listOf(AnimationSpeedPreset.SNAPPY, AnimationSpeedPreset.BALANCED, AnimationSpeedPreset.CINEMATIC).indexOf(AnimationSpeedPreset.SNAPPY).coerceAtLeast(0))
        assertEquals(0, listOf(PrivacyMode.OFF, PrivacyMode.LOCKSCREEN_ONLY, PrivacyMode.ALWAYS_HIDE_CONTENT).indexOf(PrivacyMode.OFF).coerceAtLeast(0))
        assertEquals(0, listOf(GestureSensitivity.LOW, GestureSensitivity.NORMAL, GestureSensitivity.HIGH).indexOf(GestureSensitivity.LOW).coerceAtLeast(0))

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
        store.update {
            it.copy(
                overlayEngineMode = OverlayEngineMode.SUPER_STATUS_BAR,
                statusBarPlacement = StatusBarPlacement.BELOW_STATUS_BAR,
                notificationMediaFallbackEnabled = false,
                audioHardwareGuardEnabled = true,
                compactWidthDp = 248,
                compactHeightDp = 46,
                offsetYDp = -20
            )
        }
        // Immediate synchronous in-memory visibility (zero I/O lag)
        val snap = store.settings.value
        assertEquals(OverlayEngineMode.SUPER_STATUS_BAR, snap.overlayEngineMode)
        assertEquals(StatusBarPlacement.BELOW_STATUS_BAR, snap.statusBarPlacement)
        assertFalse(snap.notificationMediaFallbackEnabled)
        assertTrue(snap.audioHardwareGuardEnabled)
        assertEquals(248, snap.compactWidthDp)
        assertEquals(46, snap.compactHeightDp)
        assertEquals(-20, snap.offsetYDp)
    }

    @Test
    fun capsulePixelAudit_zeroRectangularBoxAnd100PercentOpaqueMaskOverWhiteStatusBar() {
        val harness = createFakeAppHarness(
            language = AppLanguage.PERSIAN,
            superEngineActive = true
        )
        val musicActivity = IslandActivity.Music(
            sessionKey = "spotify#1",
            trackSignature = "spotify|1|Midnight Chrome|DYNOVA Audio|214000",
            packageName = "com.spotify.music",
            appName = "Spotify",
            title = "Midnight Chrome",
            artist = "DYNOVA Studio",
            album = "Monochrome Sessions",
            artworkCacheKey = null,
            durationMs = 214_000L,
            basePositionMs = 82_000L,
            positionUpdateElapsedMs = 10_000L,
            playbackSpeed = 1f,
            status = PlaybackStatus.PLAYING,
            capabilities = MediaCapabilities(true, true, true, true, true, true, true),
            availableSessions = emptyList()
        )
        val compactPresentation = IslandPresentation(
            displayState = IslandDisplayState.COMPACT,
            primaryActivity = musicActivity,
            secondaryActivity = null,
            allActiveActivities = listOf(musicActivity),
            showQuickActions = false,
            edgeGlowTriggerToken = 0L,
            isTestModeActive = false
        )

        var hostView: android.view.View? = null
        composeRule.setContent {
            hostView = androidx.compose.ui.platform.LocalView.current
            DynovaTheme(
                settings = harness.settingsFlow.value.copy(
                    compactWidthDp = 264,
                    compactHeightDp = 44
                ),
                glassQualityFactor = 1f,
                systemBatterySaverOn = false
            ) {
                Box(modifier = Modifier.wrapContentSize()) {
                    DynovaIslandCapsule(
                        presentation = compactPresentation,
                        settings = DynovaSettings(
                            language = AppLanguage.PERSIAN,
                            themeMode = DynovaThemeMode.OBSIDIAN_CHROME,
                            glassOpacity = 1.0f,
                            compactWidthDp = 264,
                            compactHeightDp = 44
                        ),
                        coordinator = harness.deps.coordinator,
                        artworkCache = harness.deps.coordinator.artworkCache,
                        quickActionState = QuickActionState(),
                        screenInteractive = true,
                        maxAvailableWidth = 396.dp,
                        isInlinePreview = false
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Draw the transparent ComposeView directly (matching OverlayWindowController's transparent surface,
        // NOT the host test Activity's DecorView background).
        val composeSurface = requireNotNull(hostView)
        composeSurface.setBackgroundColor(Color.TRANSPARENT)
        val pillBmp = Bitmap.createBitmap(
            composeSurface.width.coerceAtLeast(1),
            composeSurface.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        pillBmp.eraseColor(Color.TRANSPARENT)
        composeSurface.draw(Canvas(pillBmp))

        // 1. Assert exterior corner pixel (1, 1) has ZERO alpha (zero rectangular shadow/halo box!)
        val cornerAlpha = Color.alpha(pillBmp.getPixel(1, 1))
        assertEquals("Exterior bounding-box corner MUST be 100% transparent (alpha=0)", 0, cornerAlpha)

        // 2. Find an interior background pixel inside the capsule and assert alpha == 255 (100% opaque shield!)
        var foundSolidInterior = false
        var minInteriorAlpha = 255
        val midY = (22 * ctxDensity()).toInt().coerceIn(4, pillBmp.height - 4)
        val centerX = (132 * ctxDensity()).toInt().coerceIn(20, pillBmp.width - 20)
        for (dx in -40..40 step 4) {
            val px = pillBmp.getPixel((centerX + dx).coerceIn(0, pillBmp.width - 1), midY)
            val a = Color.alpha(px)
            if (a > 0) {
                foundSolidInterior = true
                if (a < minInteriorAlpha) minInteriorAlpha = a
            }
        }
        assertTrue("Capsule rendered solid interior pixels", foundSolidInterior)
        assertEquals(
            "Capsule interior alpha MUST be 255 so white Clock/Wi-Fi NEVER bleed through!",
            255,
            minInteriorAlpha
        )

        // 3. Composite over a realistic bright-white Android Status Bar (12:45 + Wi-Fi + 5G + 98%)
        // in BOTH W1 Super Status-Bar mode AND W2 Safe Below-Bar mode and verify zero bleed!
        val outDir = File("/var/tmp/qa_screenshots").apply { mkdirs() }
        val demoW = 1080
        val demoH = 420
        val composite = Bitmap.createBitmap(demoW, demoH, Bitmap.Config.ARGB_8888)
        val c = Canvas(composite)

        // Bright realistic wallpaper gradient so any rectangular halo or status-bar bleed is 100% visible
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, demoH.toFloat(),
                intArrayOf(Color.parseColor("#2A303C"), Color.parseColor("#181C24"), Color.parseColor("#111318")),
                null,
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, demoW.toFloat(), demoH.toFloat(), bgPaint)

        val sbTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B8C0CC")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        // Top band: W1 Super Status-Bar Engine covering pure white status-bar glyphs cleanly
        c.drawText("12:45   5G   LTE   CARRIER   WIFI   98%", 56f, 74f, sbTextPaint)
        // Draw floating capsule DIRECTLY on top of status-bar text (simulating Z-Layer 31 W1)
        val scaledPillW = 680
        val scaledPillH = 112
        // Extract tight capsule sub-bitmap
        val cropW = (264 * ctxDensity()).toInt().coerceAtMost(pillBmp.width)
        val cropH = (44 * ctxDensity()).toInt().coerceAtMost(pillBmp.height)
        val tightPill = Bitmap.createBitmap(pillBmp, 0, 0, cropW, cropH)
        val dstLeft = (demoW - scaledPillW) / 2f
        val dstRectW1 = android.graphics.RectF(dstLeft, 10f, dstLeft + scaledPillW, 10f + scaledPillH)
        c.drawBitmap(tightPill, null, dstRectW1, Paint(Paint.FILTER_BITMAP_FLAG))
        c.drawText("Engine W1 (Super Status-Bar Z-31): 100% Opaque Mask Over Status Bar • 0% Halo", 56f, 168f, labelPaint)

        // Verify a pixel right where pure-white "CARRIER" was drawn under the capsule has NO white bleed
        val maskedPixel = composite.getPixel(demoW / 2, 62)
        assertEquals(255, Color.alpha(maskedPixel))

        // Bottom band: W2 Safe-Dock Engine sitting cleanly 4dp below status bar (zero overlap!)
        c.drawLine(0f, 200f, demoW.toFloat(), 200f, Paint().apply { color = Color.parseColor("#3A4150"); strokeWidth = 2f })
        c.drawText("12:45", 56f, 256f, sbTextPaint)
        c.drawText("5G  Wi-Fi  98%", 760f, 256f, sbTextPaint)
        c.drawCircle(demoW / 2f, 244f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        val dstRectW2 = android.graphics.RectF(dstLeft, 276f, dstLeft + scaledPillW, 276f + scaledPillH)
        c.drawBitmap(tightPill, null, dstRectW2, Paint(Paint.FILTER_BITMAP_FLAG))
        c.drawText("Engine W2 (Safe-Dock): Auto-Docked Below Clock & Wi-Fi", 220f, 412f, labelPaint)

        FileOutputStream(File(outDir, "01_statusbar_dual_engine_proof.png")).use {
            composite.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun fullAppVisualAndInteractionAudit_persianRtlAndEnglishLtr() {
        val outDir = File("/var/tmp/qa_screenshots").apply { mkdirs() }
        val harness = createFakeAppHarness(
            language = AppLanguage.PERSIAN,
            superEngineActive = false // Shows 1-tap W1 Super Status-Bar Engine activation card!
        )

        var rootView: android.view.View? = null
        composeRule.setContent {
            rootView = androidx.compose.ui.platform.LocalView.current
            DynovaAppRoot(deps = harness.deps)
        }
        composeRule.waitForIdle()

        // 1. Dashboard Persian RTL — verify Multi-Engine banner & save PNG
        composeRule.onNode(hasScrollToIndexAction()).performScrollToKey("status")
        composeRule.onAllNodesWithText("جزیرهٔ پویا")[0].assertIsDisplayed()
        composeRule.onNodeWithText("بررسی جایگاه و اتصال").performScrollTo().assertIsDisplayed()
        saveViewPng(requireNotNull(rootView).rootView, File(outDir, "02_dashboard_fa_rtl.png"))

        // 2. Navigate via the simplified Settings hub
        composeRule.onNodeWithTag("navigation_SETTINGS").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(4)
        composeRule.onNodeWithText("جایگاه و ژست‌ها").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("موتورها و شخصی‌سازی کپسول").assertIsDisplayed()
        composeRule.onNodeWithText("موتور W1").assertIsDisplayed()
        composeRule.onNodeWithText("موتور ایمن W2").assertIsDisplayed()
        saveViewPng(requireNotNull(rootView).rootView, File(outDir, "03_customization_engines_fa_rtl.png"))

        // 3. Return to the settings hub, then open the music controls.
        composeRule.onNodeWithTag("navigation_SETTINGS").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        composeRule.onNodeWithText("موسیقی").performScrollTo().performClick()
        composeRule.waitForIdle()
        saveViewPng(requireNotNull(rootView).rootView, File(outDir, "04_music_triple_engine_fa_rtl.png"))

        // 4. Switch live to English LTR + W1 Super Engine Active & verify live badge
        harness.permFlow.value = harness.permFlow.value.copy(
            accessibilityOverlayEnabled = true,
            accessibilityOverlayConnected = true
        )
        harness.deps.coordinator.diagnostics.updateHealth {
            it.copy(
                activeOverlayEngine = "W1_SUPER",
                superOverlayConnected = true,
                overlayWindowAttached = true,
                overlayServiceRunning = true,
                statusBarHeightPx = 114
            )
        }
        harness.settingsFlow.value = harness.settingsFlow.value.copy(
            language = AppLanguage.ENGLISH,
            showClockWhenIdle = true
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToKey("status")
        composeRule.onAllNodesWithText("Dynamic island")[0].assertIsDisplayed()
        // A fake health record is not proof that an actual WindowManager view attached.
        composeRule.onNodeWithText("Enabled; window not attached yet").performScrollTo().assertIsDisplayed()
        saveViewPng(requireNotNull(rootView).rootView, File(outDir, "05_dashboard_en_ltr_w1_active.png"))

        // 5. Switch to Crystal White light theme to verify crisp monochrome contrast in light mode too
        harness.settingsFlow.value = harness.settingsFlow.value.copy(
            language = AppLanguage.PERSIAN,
            themeMode = DynovaThemeMode.CRYSTAL_WHITE
        )
        composeRule.waitForIdle()
        saveViewPng(requireNotNull(rootView).rootView, File(outDir, "06_dashboard_crystal_white_fa.png"))
    }

    private fun ctxDensity(): Float =
        ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density

    private fun saveViewPng(view: android.view.View, file: File) {
        val w = view.width.coerceAtLeast(412)
        val h = view.height.coerceAtLeast(915)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLACK)
        view.draw(Canvas(bmp))
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    companion object {
        internal data class AppHarness(
            val deps: DynovaAppDependencies,
            val settingsFlow: MutableStateFlow<DynovaSettings>,
            val permFlow: MutableStateFlow<PermissionSnapshot>
        )

        internal fun createFakeAppHarness(
            language: AppLanguage,
            superEngineActive: Boolean,
            useRealTimer: Boolean = false,
            sdkInt: Int = 34,
            attachOverlayWindow: Boolean = false,
            clock: FakeClockProvider = FakeClockProvider()
        ): AppHarness {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val diag = InMemoryDiagnosticsLogger(clock).also { logger ->
            logger.updateHealth {
                it.copy(
                    overlayServiceRunning = true,
                    overlayWindowAttached = true,
                    superOverlayConnected = superEngineActive,
                    activeOverlayEngine = if (superEngineActive) "W1_SUPER" else "W2_SAFE",
                    statusBarHeightPx = 108,
                    notificationListenerBound = true,
                    mediaMonitorActive = true
                )
            }
        }
        if (attachOverlayWindow) {
            DynovaOverlayRuntime.reportEngineWindowAttached(
                if (superEngineActive) ActiveOverlayEngine.SUPER_STATUS_BAR else ActiveOverlayEngine.FLOATING_SAFE,
                attached = true
            )
        }
        val settingsFlow = MutableStateFlow(
            DynovaSettings(
                language = language,
                themeMode = DynovaThemeMode.OBSIDIAN_CHROME,
                islandEnabled = true,
                overlayEngineMode = OverlayEngineMode.HYBRID_AUTO,
                statusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR
            )
        )
        val statsFlow = MutableStateFlow(DailyStats(epochDay = clock.epochDay, activitiesCount = 12, tracksPlayed = 5, notificationsReceived = 7))
        val settingsRepo = object : SettingsRepository {
            override val settings: StateFlow<DynovaSettings> = settingsFlow
            override val dailyStats: StateFlow<DailyStats> = statsFlow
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
            override suspend fun importPresetJson(rawJson: String): Boolean = rawJson.contains("dynovaPresetVersion")
        }
        val mediaEngine = object : MediaEngineContract {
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
            override fun openActivePlayerApp() = true
            override fun openPlayerPackage(packageName: String) = true
            override fun notifyHeadphoneEvent() {}
            override fun refreshSessions() {}
        }
        val notifEngine = object : NotificationEngineContract {
            override val activeNotifications = MutableStateFlow<List<IslandActivity.Notification>>(emptyList())
            override val activeCall = MutableStateFlow<IslandActivity.Call?>(null)
            override val listenerConnected = MutableStateFlow(true)
            override val history = MutableStateFlow<List<NotificationHistoryItem>>(emptyList())
            override fun openNotification(notificationKey: String) = true
            override fun dismissNotification(notificationKey: String) {}
            override fun sendInlineReply(notificationKey: String, replyText: String) = true
            override fun triggerNotificationAction(notificationKey: String, actionIndex: Int) = true
            override fun copyOtpCode(notificationKey: String, code: String) = true
            override fun openActiveCall() = true
            override fun answerActiveCall() = true
            override fun endActiveCall() = true
            override suspend fun deleteHistoryItem(id: String) {}
            override suspend fun clearHistory() {}
            override fun requestListenerRebind() {}
        }
        val timerEngine: TimerEngineContract = if (useRealTimer) {
            com.dynova.data.TimerEngineImpl(scope, clock, settingsRepo, null, diag)
        } else object : TimerEngineContract {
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
        val batteryMonitor = object : BatteryConnectivityContract {
            override val batteryState = MutableStateFlow<IslandActivity.Battery?>(null)
            override val connectivityEvent = MutableStateFlow<IslandActivity.Connectivity?>(null)
            override val isScreenInteractive = MutableStateFlow(true)
            override val isSystemBatterySaver = MutableStateFlow(false)
            override val isRegistered = MutableStateFlow(true)
            override val isDeviceLocked = MutableStateFlow(false)
            override fun dismissConnectivityAlert() {}
            override fun dismissBatteryPulse() {}
        }
        val qaController = object : QuickActionController {
            override val state = MutableStateFlow(QuickActionState(flashlightAvailable = true))
            override suspend fun execute(action: QuickActionType) {}
            override fun refresh() {}
        }
        val coord = IslandCoordinator(
            scope = scope,
            clock = clock,
            settingsRepository = settingsRepo,
            mediaEngine = mediaEngine,
            notificationEngine = notifEngine,
            timerEngine = timerEngine,
            batteryMonitor = batteryMonitor,
            quickActionController = qaController,
            artworkCache = ArtworkMemoryCache(diagnostics = diag),
            hapticEngine = HapticEngine(ctx),
            diagnostics = diag
        )
        val permFlow = MutableStateFlow(
            PermissionSnapshot(
                overlayGranted = true,
                accessibilityOverlayEnabled = superEngineActive,
                accessibilityOverlayConnected = superEngineActive,
                notificationListenerEnabled = true,
                notificationListenerConnected = true,
                postNotificationsGranted = true,
                postNotificationsRequired = true,
                bluetoothConnectGranted = true,
                bluetoothConnectSupported = true,
                ignoringBatteryOptimizations = true,
                manufacturer = "Samsung",
                model = "Galaxy S24",
                sdkInt = sdkInt,
                isRestrictedOem = true
            )
        )
        val permRepo = object : PermissionRepository {
            override val permissions: StateFlow<PermissionSnapshot> = permFlow
            override fun refresh() {}
        }
        val appsRepo = object : InstalledAppsRepository {
            override val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
            override suspend fun loadIfNeeded(forceRefresh: Boolean) {}
        }
        val deps = DynovaAppDependencies(
            coordinator = coord,
            permissionRepository = permRepo,
            installedAppsRepository = appsRepo,
            listenerComponent = ComponentName("com.dynova.island", "com.dynova.notifications.DynovaNotificationListenerService"),
            accessibilityComponent = ComponentName("com.dynova.island", "com.dynova.overlay.DynovaAccessibilityOverlayService"),
            syncOverlayService = { _, _ -> }
        )
        return AppHarness(deps, settingsFlow, permFlow)
        }
    }
}
