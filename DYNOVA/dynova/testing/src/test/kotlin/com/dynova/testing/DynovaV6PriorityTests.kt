package com.dynova.testing

import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class DynovaV6PriorityTests {
    private val engine = SmartPriorityEngine()
    private val music = IslandActivity.Music(
        sessionKey = "s", trackSignature = "track", packageName = "player", appName = "Player",
        title = "Track", artist = null, album = null, artworkCacheKey = null,
        durationMs = 180000L, basePositionMs = 0L, positionUpdateElapsedMs = 1000L,
        playbackSpeed = 1f, status = PlaybackStatus.PAUSED, capabilities = MediaCapabilities(),
        availableSessions = emptyList(), pausedSinceElapsedMs = 1000L
    )
    private fun input(now: Long = 1000L) = SmartPriorityEngine.ArbitrationInput(
        settings = DynovaSettings(), requestedDisplayState = IslandDisplayState.COMPACT,
        showQuickActions = false, isDeviceLocked = false, nowElapsedMs = now, cycleIndex = 0,
        music = null, call = null, timer = null, battery = null, connectivity = null,
        notifications = emptyList()
    )

    @Test fun defaultsAndIdle() {
        val s = DynovaSettings()
        assertTrue(s.autoHideWhenIdle)
        assertEquals(8, s.autoCollapseExpandedSeconds)
        assertEquals(45, s.pausedMusicTimeoutSeconds)
        assertFalse(s.volumeHudEnabled)
        assertEquals(IslandDisplayState.HIDDEN, engine.arbitrate(input()).displayState)
        assertEquals(IslandDisplayState.MINIMAL, engine.arbitrate(input().copy(settings = s.copy(autoHideWhenIdle = false))).displayState)
    }

    @Test fun pausedPlaybackSleepsAndCanBeDismissed() {
        val before = engine.arbitrate(input(45999L).copy(music = music))
        assertEquals(music, before.primaryActivity)
        assertEquals(46000L, before.nextExpiryElapsedMs)
        assertNull(engine.arbitrate(input(46000L).copy(music = music)).primaryActivity)
        assertNull(engine.arbitrate(input().copy(music = music, dismissedPausedMusicSig = "track")).primaryActivity)
        assertNotNull(engine.arbitrate(input(999999L).copy(music = music, settings = DynovaSettings(pausedMusicTimeoutSeconds = 0))).primaryActivity)
        assertNotNull(engine.arbitrate(input(999999L).copy(music = music, requestedDisplayState = IslandDisplayState.EXPANDED)).primaryActivity)
    }

    @Test fun heldNotificationSurvivesItsExpiryOnlyWhileExpanded() {
        val n = IslandActivity.Notification(notificationKey = "n", packageName = "msg", appName = "Chat",
            title = "Hi", body = "Hello", postTimeMs = 1L, alertUntilElapsedMs = 10L,
            isContentRedacted = false, forceCompactOnly = false, priorityBoost = false, canOpen = true,
            systemSmartReplies = listOf("Yes", "No"))
        val base = input(100L).copy(notifications = listOf(n), heldNotificationKey = "n")
        assertNull(engine.arbitrate(base).primaryActivity)
        val held = engine.arbitrate(base.copy(requestedDisplayState = IslandDisplayState.EXPANDED)).primaryActivity
        assertEquals(listOf("Yes", "No"), (held as IslandActivity.Notification).systemSmartReplies)
    }

    @Test fun volumeHudIsOptInAndDoesNotStealExpandedMusic() {
        val volume = IslandActivity.Connectivity("volume", ConnectivityEventKind.VOLUME_CHANGED, null, 55, 5000L)
        val base = input().copy(connectivity = volume)
        assertNull(engine.arbitrate(base).primaryActivity)
        val optedIn = base.copy(settings = DynovaSettings(volumeHudEnabled = true))
        assertEquals(volume, engine.arbitrate(optedIn).primaryActivity)
        val playing = music.copy(status = PlaybackStatus.PLAYING)
        val expanded = engine.arbitrate(optedIn.copy(music = playing, requestedDisplayState = IslandDisplayState.EXPANDED))
        assertEquals(playing, expanded.primaryActivity)
        assertFalse(expanded.allActiveActivities.contains(volume))
    }
}
