package com.dynova.testing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.view.View
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.HapticEngine
import com.dynova.core.InMemoryDiagnosticsLogger
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.engine.OtpCodeExtractor
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.MediaCapabilities
import com.dynova.domain.model.PlaybackStatus
import com.dynova.domain.model.PrivacyMode
import com.dynova.domain.model.QuickActionState
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DisplayOverlayMetrics
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.IslandCoordinator
import com.dynova.overlay.OverlayGeometryEngine
import com.dynova.overlay.TestScenario
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * DYNOVA v4.0 Hardware Fusion, AGSL Optics, OTP, Inline-Reply, Incoming Call Auto-Expand,
 * and Native Skia Pixel Verification Suite.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DynovaV4HardwareAndInteractionTests {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun otpExtractor_extractsPersianRamzePooyaAndEnglish2faWhileRejectingPricesAndYears() {
        // Persian Ramz-e-Pooya with Persian digits
        assertEquals(
            "482915",
            OtpCodeExtractor.extract(
                title = "بانک ملت",
                body = "خرید اینترنتی مبلغ ۲۵۰,۰۰۰ ریال\nرمز پویا: ۴۸۲۹۱۵"
            )
        )
        // Persian OTP code
        assertEquals(
            "73910",
            OtpCodeExtractor.extract(
                title = "اسنپ",
                body = "کد تایید ورود شما به اسنپ: ۷۳۹۱۰"
            )
        )
        // Google G-code
        assertEquals(
            "839201",
            OtpCodeExtractor.extract(
                title = "Google",
                body = "G-839201 is your Google verification code."
            )
        )
        // WhatsApp hyphenated 6-digit code
        assertEquals(
            "614928",
            OtpCodeExtractor.extract(
                title = "WhatsApp",
                body = "Your WhatsApp code: 614-928. Don't share this code."
            )
        )
        // Arabic-Indic digits
        assertEquals(
            "904217",
            OtpCodeExtractor.extract(
                title = "Telegram",
                body = "رمز التحقق: ٩٠٤٢١٧"
            )
        )
        // Reject casual chat messages with years or prices and no OTP context
        assertNull(
            OtpCodeExtractor.extract(
                title = "Ali",
                body = "See you in 2026 at gate 1420!"
            )
        )
        assertNull(
            OtpCodeExtractor.extract(
                title = "فروشگاه",
                body = "سفارش شما به مبلغ 450000 تومان ثبت شد"
            )
        )
    }

    @Test
    fun smartPriorityV4_incomingCallAutoExpands_transientPopOverSplitsWithMusic_andReplyHoldsFocus() {
        val engine = SmartPriorityEngine()
        val now = 50_000L
        val music = IslandActivity.Music(
            sessionKey = "spotify",
            trackSignature = "sig1",
            packageName = "com.spotify.music",
            appName = "Spotify",
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy",
            artworkCacheKey = null,
            accentColorArgb = 0xFFE11D48.toInt(),
            durationMs = 230_000L,
            basePositionMs = 45_000L,
            positionUpdateElapsedMs = now,
            playbackSpeed = 1f,
            status = PlaybackStatus.PLAYING,
            capabilities = MediaCapabilities(true, true, true, true, true, true, true),
            availableSessions = emptyList()
        )
        val otpNotif = IslandActivity.Notification(
            notificationKey = "sms_1",
            packageName = "com.google.android.apps.messaging",
            appName = "Messages",
            title = "Bank",
            body = "OTP code: 591824",
            otpCode = "591824",
            canInlineReply = true,
            replyLabel = "Reply",
            postTimeMs = 1_700_000_000_000L,
            alertUntilElapsedMs = now + 6_000L,
            isContentRedacted = false,
            forceCompactOnly = false,
            priorityBoost = true,
            canOpen = true
        )

        // 1. Fresh OTP notification surfaces ahead of ongoing music AND keeps music as split droplet!
        val splitResult = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(musicPriorityBoost = false),
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = music,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(otpNotif)
            )
        )
        assertEquals(IslandDisplayState.MULTI_ACTIVITY, splitResult.displayState)
        assertTrue(splitResult.primaryActivity is IslandActivity.Notification)
        assertTrue(splitResult.secondaryActivity is IslandActivity.Music)
        assertEquals(now + 6_000L, splitResult.nextExpiryElapsedMs)

        // 2. Once alert window expires, seamlessly returns to compact Music!
        val afterExpiry = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(),
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now + 6_500L,
                cycleIndex = 0,
                music = music,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(otpNotif)
            )
        )
        assertEquals(IslandDisplayState.COMPACT, afterExpiry.displayState)
        assertTrue(afterExpiry.primaryActivity is IslandActivity.Music)

        // 3. While typing an inline reply, notification NEVER expires mid-sentence!
        val heldReply = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(),
                requestedDisplayState = IslandDisplayState.EXPANDED,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now + 20_000L,
                cycleIndex = 0,
                music = music,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(otpNotif),
                holdExpandedForReply = true
            )
        )
        assertEquals(IslandDisplayState.EXPANDED, heldReply.displayState)
        assertTrue(heldReply.primaryActivity is IslandActivity.Notification)

        // 4. Lockscreen privacy strips otpCode, canInlineReply, title, and body!
        val lockedNotif = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(privacyMode = PrivacyMode.LOCKSCREEN_ONLY),
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = true,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = null,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(otpNotif)
            )
        ).primaryActivity as IslandActivity.Notification
        assertTrue(lockedNotif.isContentRedacted)
        assertNull(lockedNotif.otpCode)
        assertFalse(lockedNotif.canInlineReply)
        assertNull(lockedNotif.title)
        assertNull(lockedNotif.body)

        // 5. Incoming call ALWAYS auto-expands immediately so user can Answer/Decline in 1 tap!
        val incomingCall = IslandActivity.Call(
            callKey = "call_1",
            packageName = "com.google.android.dialer",
            appName = "Phone",
            callerLabel = "Nima",
            callStatus = CallStatus.INCOMING,
            callStartElapsedMs = null,
            isPrivateRedacted = false,
            canOpenCall = true,
            canAnswer = true,
            canEnd = true
        )
        val callPres = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(autoExpandIncomingCall = true),
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = music,
                call = incomingCall,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(otpNotif)
            )
        )
        assertEquals(IslandDisplayState.EXPANDED, callPres.displayState)
        assertTrue(callPres.primaryActivity is IslandActivity.Call)

        // 6. Live Flashlight stays visible when idle!
        val torchPres = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(autoHideWhenIdle = true, flashlightActivityEnabled = true),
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
                notifications = emptyList(),
                activeTorch = IslandActivity.Connectivity(
                    eventId = "torch",
                    kind = ConnectivityEventKind.FLASHLIGHT_ON,
                    deviceName = null,
                    batteryPercent = null,
                    alertUntilElapsedMs = Long.MAX_VALUE,
                    isPersistentActive = true
                )
            )
        )
        assertEquals(IslandDisplayState.COMPACT, torchPres.displayState)
        assertEquals(
            ConnectivityEventKind.FLASHLIGHT_ON,
            (torchPres.primaryActivity as IslandActivity.Connectivity).kind
        )
    }

    @Test
    fun discreteWindowGeometryAndAlbumAccent_eliminatePerFrameResizeAndExtractTrueHue() {
        val metrics = DisplayOverlayMetrics(
            widthPx = 1080,
            heightPx = 2400,
            density = 3f,
            isLandscape = false,
            statusBarHeightPx = 102,
            hasCutout = true,
            cutoutCenterXPx = 540,
            cutoutCenterYPx = 51,
            cutoutTopHeightPx = 87,
            cutoutWidthPx = 72
        )
        val settings = DynovaSettings()
        val idleSpec = OverlayGeometryEngine.computePlacement(
            metrics = metrics,
            settings = settings,
            displayState = IslandDisplayState.COMPACT,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR,
            presentation = com.dynova.domain.model.IslandPresentation(primaryActivity = null)
        )
        val activeSpec = OverlayGeometryEngine.computePlacement(
            metrics = metrics,
            settings = settings,
            displayState = IslandDisplayState.COMPACT,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val expandedSpec = OverlayGeometryEngine.computePlacement(
            metrics = metrics,
            settings = settings,
            displayState = IslandDisplayState.EXPANDED,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertTrue("Idle width < Active width < Expanded width", idleSpec.windowWidthPx < activeSpec.windowWidthPx)
        assertTrue("Active width < Expanded width", activeSpec.windowWidthPx < expandedSpec.windowWidthPx)
        assertTrue("Leaves >160px free status bar on each side with v6 activity margin", (1080 - activeSpec.windowWidthPx) / 2 > 160)

        // Album cover vibrant accent extraction test
        val cache = ArtworkMemoryCache()
        val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        Canvas(cover).drawRect(
            0f, 0f, 64f, 64f,
            Paint().apply {
                shader = LinearGradient(0f, 0f, 64f, 64f, Color.rgb(230, 50, 80), Color.rgb(120, 20, 40), Shader.TileMode.CLAMP)
            }
        )
        val accent = cache.extractAlbumAccentArgb(cover)
        assertNotNull("Vibrant crimson cover must produce vivid accent", accent)
        assertTrue("Extracted accent preserves warm red dominance", Color.red(accent ?: 0) > Color.blue(accent ?: 0))
    }

    @Test
    fun nativeSkiaPixelAudit_provesPureZeroNitOledCameraFusionAndRendersV4Showcase() {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(
            language = AppLanguage.ENGLISH,
            superEngineActive = true
        )
        harness.settingsFlow.value = harness.settingsFlow.value.copy(
            pureOledBlackCapsule = true,
            agslLiquidShaderEnabled = true,
            cutoutSafeGapDp = 34
        )
        val coord = harness.deps.coordinator
        val artCache = coord.artworkCache
        val outDir = File("/var/tmp/qa_screenshots").apply { mkdirs() }

        var hostView: View? = null
        composeRule.setContent {
            hostView = LocalView.current
            val s by harness.settingsFlow.collectAsState()
            val pres by coord.presentation.collectAsState()
            DynovaTheme(settings = s) {
                // Bright studio wallpaper so any non-black camera gap or rectangular halo is instantly caught!
                Column(
                    modifier = Modifier
                        .width(412.dp)
                        .background(androidx.compose.ui.graphics.Color(0xFF283248))
                        .padding(vertical = 18.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        DynovaIslandCapsule(
                            presentation = pres.copy(isMediumCard = false),
                            settings = s,
                            coordinator = coord,
                            artworkCache = artCache,
                            quickActionState = QuickActionState(
                                flashlightAvailable = true,
                                superActionsAvailable = true
                            ),
                            screenInteractive = true,
                            maxAvailableWidth = 388.dp,
                            cutoutCenterGapDp = 34.dp,
                            liveBatteryPercent = 88
                        )
                    }
                }
            }
        }

        fun renderRoot(): Bitmap {
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(800L)
            composeRule.waitForIdle()
            val v = requireNotNull(hostView)
            val w = v.width.coerceAtLeast(1)
            val h = v.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
            return bmp
        }

        // Render 1: Compact Camera-Wing Music Pill -> verify exact #000000 at center camera punch-hole!
        composeRule.runOnIdle { coord.startTestScenario(TestScenario.MUSIC) }
        val musicCompactBmp = renderRoot()
        savePng(musicCompactBmp, File(outDir, "v4_1_compact_music_camera_fused.png"))

        // Verify dead-center pixel of the capsule (y = 18dp pad + 18dp half-pill = 36dp = 108px @ xxhdpi)
        // where the physical front camera hole lives is EXACT #000000 (R=0,G=0,B=0,A=255)!
        val cx = musicCompactBmp.width / 2
        val cy = (36f * requireNotNull(hostView).resources.displayMetrics.density).toInt().coerceIn(0, musicCompactBmp.height - 1)
        val centerPx = musicCompactBmp.getPixel(cx, cy)
        assertEquals("Center camera pixel must be 100% opaque", 255, Color.alpha(centerPx))
        assertEquals("Center camera pixel R must be exact 0 (pure AMOLED black)", 0, Color.red(centerPx))
        assertEquals("Center camera pixel G must be exact 0 (pure AMOLED black)", 0, Color.green(centerPx))
        assertEquals("Center camera pixel B must be exact 0 (pure AMOLED black)", 0, Color.blue(centerPx))

        // Render 2: Expanded Music Studio with Album Art + Ambient Wash + Seek Bar + Controls
        composeRule.runOnIdle { coord.setDisplayState(IslandDisplayState.EXPANDED) }
        savePng(renderRoot(), File(outDir, "v4_2_expanded_music_studio.png"))

        // Render 3: Auto-Expanded iOS 18 Incoming Call Banner (Emerald Answer + Coral Decline)
        composeRule.runOnIdle { coord.startTestScenario(TestScenario.INCOMING_CALL) }
        composeRule.waitForIdle()
        assertEquals(IslandDisplayState.EXPANDED, coord.presentation.value.displayState)
        savePng(renderRoot(), File(outDir, "v4_3_incoming_call_banner.png"))

        // Render 4: OTP Code Detection + 1-Tap Copy Expanded Card
        composeRule.runOnIdle {
            coord.startTestScenario(TestScenario.OTP_SMS)
            coord.setDisplayState(IslandDisplayState.EXPANDED)
        }
        savePng(renderRoot(), File(outDir, "v4_4_otp_quick_copy.png"))

        // Render 5: Multi-Island Split Droplet (AGSL Metaball Pair)
        composeRule.runOnIdle { coord.startTestScenario(TestScenario.MULTI_ISLAND) }
        savePng(renderRoot(), File(outDir, "v4_5_split_metaball_droplet.png"))
    }

    private fun savePng(bitmap: Bitmap, file: File) {
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
