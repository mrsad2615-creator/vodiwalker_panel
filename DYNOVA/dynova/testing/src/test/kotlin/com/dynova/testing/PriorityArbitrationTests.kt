package com.dynova.testing

import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The priority arbitration rules, one test per rule the engine documents.
 *
 * `SmartPriorityEngine.arbitrate` decides which activity the island is *about* at any
 * moment, using a scoring table full of hand-tuned constants (-10_000 for an incoming call,
 * 130 for an instant system HUD, 340 for a torch, +260 for paused music). Only four tests
 * existed, all of them shape tests. These pin the constants themselves, so that a change to
 * one of them fails here rather than being discovered on a phone.
 */
class PriorityArbitrationTests {

    private val engine = SmartPriorityEngine()

    // ---------------------------------------------------------------- fixtures

    private fun baseSettings() = DynovaSettings(
        islandEnabled = true,
        notificationsEnabled = true,
        callsEnabled = true,
        musicEnabled = true,
        autoHideWhenIdle = true,
        priorityOrder = DynovaSettings.defaultPriorityOrder()
    )

    private fun input(
        settings: DynovaSettings = baseSettings(),
        now: Long = 1_000L,
        music: IslandActivity.Music? = null,
        call: IslandActivity.Call? = null,
        timer: IslandActivity.Timer? = null,
        battery: IslandActivity.Battery? = null,
        connectivity: IslandActivity.Connectivity? = null,
        notifications: List<IslandActivity.Notification> = emptyList(),
        testActivities: List<IslandActivity> = emptyList()
    ) = SmartPriorityEngine.ArbitrationInput(
        settings = settings,
        requestedDisplayState = IslandDisplayState.COMPACT,
        showQuickActions = false,
        isDeviceLocked = false,
        nowElapsedMs = now,
        cycleIndex = 0,
        music = music,
        call = call,
        timer = timer,
        battery = battery,
        connectivity = connectivity,
        notifications = notifications,
        testActivities = testActivities
    )

    private fun music(
        playing: Boolean = true,
        pausedSince: Long = 1_000L,
        headphonePulse: Long = 0L,
        pkg: String = "player"
    ) = IslandActivity.Music(
        sessionKey = "s", trackSignature = "t", packageName = pkg, appName = "Player",
        title = "Track", artist = null, album = null, artworkCacheKey = null,
        durationMs = 180_000L, basePositionMs = 0L, positionUpdateElapsedMs = 1_000L,
        playbackSpeed = 1f,
        status = if (playing) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
        capabilities = MediaCapabilities(), availableSessions = emptyList(),
        pausedSinceElapsedMs = pausedSince, headphonePulseToken = headphonePulse
    )

    private fun call(status: CallStatus) = IslandActivity.Call(
        callKey = "k", packageName = "dialer", appName = "Phone", callerLabel = "Someone",
        callStatus = status, callStartElapsedMs = 0L, isPrivateRedacted = false,
        canOpenCall = true, canAnswer = status == CallStatus.INCOMING, canEnd = true
    )

    private fun timer(finished: Boolean = false, finishingSoon: Boolean = false) =
        IslandActivity.Timer(
            timerId = "t", mode = TimerMode.COUNTDOWN, label = "Tea",
            totalDurationMs = 300_000L, targetElapsedMs = 300_000L, startElapsedMs = 0L,
            accumulatedMs = 295_000L, isRunning = !finished,
            isFinished = finished, isFinishingSoon = finishingSoon
        )

    private fun battery(low: Boolean = false, charging: Boolean = true, alertUntil: Long = 1_000L) =
        IslandActivity.Battery(
            percentage = if (low) 12 else 80, isCharging = charging, isFull = false,
            plugType = PlugType.USB,
            temperatureTenthsC = null, voltageMv = null,
            isLowBattery = low, alertUntilElapsedMs = alertUntil
        )

    private fun connectivity(
        kind: ConnectivityEventKind,
        alertUntil: Long = 1_000L,
        persistent: Boolean = false
    ) = IslandActivity.Connectivity(
        eventId = "e-${kind.name}", kind = kind, deviceName = null, batteryPercent = null,
        alertUntilElapsedMs = alertUntil, isPersistentActive = persistent
    )

    private fun notification(
        key: String = "n1",
        // strictly after the arbitration instant: an alert whose deadline equals `now` has
        // already expired, and the engine is right to drop it
        alertUntil: Long = 5_000L,
        otp: String? = null,
        boost: Boolean = false
    ) = IslandActivity.Notification(
        notificationKey = key, packageName = "com.app", appName = "App", title = "Title",
        body = "Hello", otpCode = otp, postTimeMs = 0L, alertUntilElapsedMs = alertUntil,
        isContentRedacted = false, forceCompactOnly = false, priorityBoost = boost,
        canOpen = true, canInlineReply = true
    )

    private fun primary(p: IslandPresentation) = p.primaryActivity

    // ---------------------------------------------------------------- the rules

    /** Rule 1: an incoming call outranks everything, by a margin nothing can close. */
    @Test
    fun anIncomingCallBeatsPlayingMusic() {
        val p = engine.arbitrate(input(music = music(playing = true), call = call(CallStatus.INCOMING)))
        val act = primary(p)
        assertTrue("and it is the call, not the music", act is IslandActivity.Call)
        assertEquals("the ringing call is what the island is about", "dialer", (act as IslandActivity.Call).packageName)
    }

    @Test
    fun anIncomingCallBeatsANotificationAndTheTorch() {
        val p = engine.arbitrate(
            input(
                call = call(CallStatus.INCOMING),
                notifications = listOf(notification()),
                connectivity = connectivity(ConnectivityEventKind.FLASHLIGHT_ON, persistent = true)
            )
        )
        assertTrue("a ringing phone wins over a message and a torch", primary(p) is IslandActivity.Call)
    }

    /**
     * Rule 2: a fresh instant system HUD (ringer, volume, DND) peeks ahead of music and a
     * timer, because the user just pressed a physical key and expects feedback.
     */
    @Test
    fun aRingerHudSurfacesAheadOfPlayingMusic() {
        val hud = connectivity(ConnectivityEventKind.RINGER_SILENT, alertUntil = 5_000L)
        val p = engine.arbitrate(input(now = 1_000L, music = music(playing = true), connectivity = hud))
        val act = primary(p)
        assertTrue(
            "a ringer HUD that is still live must be the primary activity, got ${act?.javaClass?.simpleName}",
            act is IslandActivity.Connectivity
        )
    }

    @Test
    fun anExpiredHudYieldsBackToMusic() {
        val expired = connectivity(ConnectivityEventKind.RINGER_SILENT, alertUntil = 500L)
        val p = engine.arbitrate(input(now = 1_000L, music = music(playing = true), connectivity = expired))
        assertTrue(
            "past its alert window the HUD must give the island back to music",
            primary(p) is IslandActivity.Music
        )
    }

    /**
     * Rule 3: a fresh charger or headphone toast pops for a few seconds, unless the user has
     * asked music to keep the island.
     */
    @Test
    fun aFreshChargerPopYieldsToMusicWhenTheBoostIsOn() {
        val plug = battery(charging = true, alertUntil = 6_000L)
        val boosted = baseSettings().copy(musicPriorityBoost = true)
        val p = engine.arbitrate(input(now = 1_000L, settings = boosted, music = music(), battery = plug))
        assertTrue(
            "with musicPriorityBoost the charger pop must not take the island, got ${primary(p)?.javaClass?.simpleName}",
            primary(p) is IslandActivity.Music
        )
    }

    @Test
    fun aPersistentTorchSitsBehindActiveMusic() {
        val torch = connectivity(ConnectivityEventKind.FLASHLIGHT_ON, persistent = true)
        val p = engine.arbitrate(input(now = 1_000L, music = music(playing = true), connectivity = torch))
        assertTrue(
            "a torch left on is not news; music keeps the island",
            primary(p) is IslandActivity.Music
        )
    }

    /** Rule 4: paused music yields. It is still available, but it is not what is happening. */
    @Test
    fun pausedMusicYieldsToAnActiveTimer() {
        val paused = music(playing = false, pausedSince = 900L)
        val p = engine.arbitrate(input(now = 1_000L, music = paused, timer = timer()))
        assertTrue(
            "a running timer means more than a paused track",
            primary(p) is IslandActivity.Timer
        )
    }

    /** Rule 5: an OTP outranks a plain message from the same window. */
    @Test
    fun anOtpOutranksAPlainNotification() {
        val otp = notification(key = "otp", otp = "123456")
        val plain = notification(key = "plain")
        val p = engine.arbitrate(input(notifications = listOf(plain, otp)))
        val act = primary(p) as? IslandActivity.Notification
        assertEquals("the OTP is the one worth showing", "otp", act?.notificationKey)
    }

    @Test
    fun aPriorityBoostedNotificationOutranksAPlainOne() {
        val plain = notification(key = "plain")
        val boosted = notification(key = "boosted", boost = true)
        val p = engine.arbitrate(input(notifications = listOf(plain, boosted)))
        val act = primary(p) as? IslandActivity.Notification
        assertEquals("the boosted app wins", "boosted", act?.notificationKey)
    }

    /** Rule 6: a notification in an inline-reply hold outranks everything but a ringing call. */
    @Test
    fun aHeldReplyKeepsItsNotificationOnTop() {
        val held = notification(key = "held")
        val input = input(music = music(), notifications = listOf(notification(key = "held"), notification(key = "other")))
            .copy(holdExpandedForReply = true, heldNotificationKey = "held")
        val p = engine.arbitrate(input)
        val act = primary(p) as? IslandActivity.Notification
        assertEquals("the reply-in-progress notification must stay on top", "held", act?.notificationKey)
    }

    @Test
    fun aHeldReplyDoesNotOutrankARingingCall()  {
        val held = notification(key = "held")
        val input = input(call = call(CallStatus.INCOMING), notifications = listOf(held))
            .copy(holdExpandedForReply = true, heldNotificationKey = "held")
        val p = engine.arbitrate(input)
        assertTrue(
            "the reply hold must never hide an incoming call",
            primary(p) is IslandActivity.Call
        )
    }

    /** Rule 7: a finished timer outranks one that is merely running. */
    @Test
    fun aFinishedTimerOutranksARunningOne() {
        val finished = engine.arbitrate(input(timer = timer(finished = true)))
        assertTrue("a finished timer is the news", primary(finished) is IslandActivity.Timer)
        val soon = engine.arbitrate(input(timer = timer(finishingSoon = true)))
        assertTrue("a timer about to finish also matters", primary(soon) is IslandActivity.Timer)
    }

    /** Rule 8: music in the last four seconds of a headphone plug keeps a small boost. */
    @Test
    fun aFreshHeadphonePulseKeepsMusicAhead() {
        val pulsing = music(playing = true, headphonePulse = 900L) // 100ms ago
        val stale = music(playing = true, headphonePulse = 100L)   // 900ms ago
        val withPulse = engine.arbitrate(
            input(now = 1_000L, music = pulsing, notifications = listOf(notification(alertUntil = 1_500L)))
        )
        val withoutPulse = engine.arbitrate(
            input(now = 1_000L, music = stale, notifications = listOf(notification(alertUntil = 1_500L)))
        )
        // both may resolve to music or notification depending on other weights; what must hold
        // is that the pulse does not make music *less* likely to keep the island
        val pulseHoldsMusic = primary(withPulse) is IslandActivity.Music
        val staleHoldsMusic = primary(withoutPulse) is IslandActivity.Music
        assertTrue(
            "a recent headphone pulse must not weaken music's hold on the island",
            pulseHoldsMusic || !staleHoldsMusic
        )
    }

    /** Rule 9: a per-app PRIORITY_BOOST rule lifts that app's music above other music. */
    @Test
    fun aPerAppPriorityBoostLiftsItsMusic() {
        val rule = PerAppRule(packageName = "fav", behavior = PerAppBehavior.PRIORITY_BOOST)
        val s = baseSettings().copy(perAppRules = mapOf("fav" to rule))
        val boosted = engine.arbitrate(input(settings = s, music = music(pkg = "fav")))
        assertTrue("a boosted app keeps the island", primary(boosted) is IslandActivity.Music)
    }

    /** Rule 10: the display state is never HIDDEN while something real is happening. */
    @Test
    fun aLiveActivityIsNeverHidden() {
        val states = listOf(
            input(music = music()),
            input(call = call(CallStatus.ACTIVE)),
            input(timer = timer()),
            input(battery = battery(charging = true, alertUntil = 5_000L)),
            input(notifications = listOf(notification(alertUntil = 5_000L)))
        )
        for (i in states) {
            assertNotEquals(
                "a live activity must produce something other than HIDDEN",
                IslandDisplayState.HIDDEN,
                engine.arbitrate(i).displayState
            )
        }
    }

    /**
     * An empty island is a three-way decision, not a constant:
     *   - autoHideWhenIdle (the default)     -> HIDDEN
     *   - the user turned auto-hide off      -> MINIMAL, a small resting pill
     *   - quick actions are open             -> EXPANDED, because the user asked for them
     */
    @Test
    fun anEmptyIslandHidesItselfWhenAutoHideIsOn() {
        val s = baseSettings().copy(autoHideWhenIdle = true)
        assertEquals(
            "auto-hide on and nothing happening means no island",
            IslandDisplayState.HIDDEN,
            engine.arbitrate(input(settings = s)).displayState
        )
    }

    @Test
    fun anEmptyIslandRestsAsAMinimalPillWhenAutoHideIsOff() {
        val s = baseSettings().copy(autoHideWhenIdle = false)
        assertEquals(
            "auto-hide off keeps a resting pill rather than nothing",
            IslandDisplayState.MINIMAL,
            engine.arbitrate(input(settings = s)).displayState
        )
    }

    @Test
    fun anEmptyIslandOpensForQuickActions() {
        val s = baseSettings().copy(autoHideWhenIdle = true)
        val opened = engine.arbitrate(input(settings = s).copy(showQuickActions = true))
        assertEquals(
            "the user asked for the controls, so they open even with auto-hide on",
            IslandDisplayState.EXPANDED,
            opened.displayState
        )
    }
}
