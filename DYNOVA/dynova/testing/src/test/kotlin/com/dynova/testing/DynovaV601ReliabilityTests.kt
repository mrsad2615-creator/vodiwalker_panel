package com.dynova.testing

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Color
import com.dynova.core.ArtworkMemoryCache
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.*
import com.dynova.notifications.NotificationRoutingPolicy
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DisplayOverlayMetrics
import com.dynova.overlay.OverlayGeometryEngine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DynovaV601ReliabilityTests {
    @Test fun sameAnchorForCompactExpandedAndLatchedWindow() {
        val metrics = DisplayOverlayMetrics(1080, 2400, 3f, false, 102, true, 560, 48, 90, 70)
        val settings = DynovaSettings(offsetXDp = 12)
        val compact = OverlayGeometryEngine.computePlacement(metrics, settings, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR)
        val expanded = OverlayGeometryEngine.computePlacement(metrics, settings, IslandDisplayState.EXPANDED, ActiveOverlayEngine.SUPER_STATUS_BAR)
        val collapsing = OverlayGeometryEngine.computePlacement(metrics, settings, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR, forceExpandedCanvas = true)
        assertEquals(compact.xPx, expanded.xPx)
        assertEquals(expanded.xPx, collapsing.xPx)
        assertEquals(expanded.windowWidthPx, collapsing.windowWidthPx)
        assertTrue(compact.xPx != 0)
    }
    @Test fun routesSystemOngoingAndSummariesButNotOwn() {
        assertTrue(NotificationRoutingPolicy.acceptForRouting("android", "com.dynova", 0))
        assertTrue(NotificationRoutingPolicy.acceptForRouting("com.android.systemui", "com.dynova", Notification.FLAG_ONGOING_EVENT))
        assertTrue(NotificationRoutingPolicy.acceptForRouting("chat.app", "com.dynova", Notification.FLAG_FOREGROUND_SERVICE))
        assertFalse(NotificationRoutingPolicy.acceptForRouting("com.dynova", "com.dynova", 0))
        assertTrue(NotificationRoutingPolicy.acceptForRouting("chat.app", "com.dynova", Notification.FLAG_GROUP_SUMMARY))
    }
    @Test fun incomingNotificationSurfacesDespiteMusicBoost() {
        val n = IslandActivity.Notification("n", "chat", "Chat", "Hello", "Message", postTimeMs = 1, alertUntilElapsedMs = 10000, isContentRedacted = false, forceCompactOnly = false, priorityBoost = false, canOpen = true)
        val m = IslandActivity.Music("s", "t", "player", "Player", "Song", null, null, null, durationMs = 10000, basePositionMs = 0, positionUpdateElapsedMs = 0, playbackSpeed = 1f, status = PlaybackStatus.PLAYING, capabilities = MediaCapabilities(), availableSessions = emptyList())
        val result = SmartPriorityEngine().arbitrate(SmartPriorityEngine.ArbitrationInput(DynovaSettings(musicPriorityBoost = true), IslandDisplayState.COMPACT, false, false, 1000, 0, m, null, null, null, null, listOf(n)))
        assertEquals(n, result.primaryActivity)
    }
    @Test fun darkAlbumColorsRemainVividAndBounded() {
        val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        cover.eraseColor(Color.rgb(90, 20, 45))
        val triad = requireNotNull(ArtworkMemoryCache().extractAlbumTriad(cover))
        val hsv = FloatArray(3)
        for (color in listOf(triad.primaryArgb, triad.secondaryArgb, triad.tertiaryArgb)) {
            Color.colorToHSV(color, hsv)
            assertTrue("colors should be luminous", hsv[2] >= 0.92f)
            assertTrue("avoid harsh oversaturation", hsv[1] <= 0.78f)
        }
    }
}
