package com.dynova.testing

import com.dynova.domain.engine.GestureIntent
import com.dynova.domain.engine.GestureIntent.Context
import com.dynova.domain.engine.GestureIntent.Intent
import com.dynova.domain.engine.GestureIntent.Prefs
import com.dynova.domain.engine.IslandSurface
import com.dynova.domain.model.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The gesture truth table.
 *
 * `executeGesture` was 400 lines of nested `when` with haptics and state writes
 * interleaved, so the mapping from "which gesture" plus "what is on screen" to "what
 * happens" existed only as reading order. Every bug in that shape is a boring one — a
 * swipe that does nothing on a compact island, a composer that opens after the user turned
 * reply off, a cycle gesture that ticks and then has nothing to cycle to.
 *
 * These tests read as the table.
 */
class GestureIntentTests {

    private val defaultPrefs = Prefs(
        alwaysCompact = false,
        inlineReplyEnabled = true,
        quickActionsEnabled = true,
        privacyMode = PrivacyMode.LOCKSCREEN_ONLY,
        multiIslandEnabled = true
    )

    private fun music() = IslandActivity.Music(
        sessionKey = "s1", trackSignature = "sig", packageName = "com.spotify", appName = "Spotify",
        title = "Song", artist = "Artist", album = null, artworkCacheKey = null,
        durationMs = 200_000L, basePositionMs = 0L, positionUpdateElapsedMs = 0L,
        playbackSpeed = 1f, status = PlaybackStatus.PLAYING,
        capabilities = MediaCapabilities(canTogglePlayPause = true, canSkipNext = true, canSkipPrevious = true),
        availableSessions = emptyList()
    )

    private fun notification(
        reply: Boolean = true,
        redacted: Boolean = false,
        key: String = "n1"
    ) = IslandActivity.Notification(
        notificationKey = key, packageName = "com.telegram", appName = "Telegram",
        title = "Sara", body = "hi", postTimeMs = 0L, alertUntilElapsedMs = 60_000L,
        isContentRedacted = redacted, forceCompactOnly = false, priorityBoost = false,
        canOpen = true, canInlineReply = reply
    )

    private fun call() = IslandActivity.Call(
        callKey = "c", packageName = "dialer", appName = "Phone", callerLabel = "Sara",
        avatarCacheKey = null, callStatus = CallStatus.INCOMING,
        callStartElapsedMs = 0L, isPrivateRedacted = false,
        canOpenCall = true, canAnswer = true, canEnd = true
    )

    private fun context(
        action: GestureAction,
        state: IslandDisplayState = IslandDisplayState.COMPACT,
        primary: IslandActivity? = null,
        activeCount: Int = 1,
        noteCount: Int = 1,
        quickActions: Boolean = false,
        composer: Boolean = false,
        held: String? = null,
        locked: Boolean = false
    ) = Context(action, state, primary, activeCount, noteCount, quickActions, composer, held, locked)

    private fun resolve(c: Context, prefs: Prefs = defaultPrefs) = GestureIntent.resolve(c, prefs)

    // ---------------------------------------------------------------- always compact

    @Test
    fun alwaysCompactRefusesToOpenButStillCollapses() {
        val p = defaultPrefs.copy(alwaysCompact = true)
        assertEquals(Intent.Acknowledge,
            resolve(context(GestureAction.EXPAND_OR_COLLAPSE, primary = music()), p))
        assertEquals("a compact-only island still closes when asked",
            Intent.Collapse,
            resolve(context(GestureAction.EXPAND_OR_COLLAPSE, state = IslandDisplayState.EXPANDED), p))
    }

    @Test
    fun alwaysCompactNeverOpensTheComposer() {
        val p = defaultPrefs.copy(alwaysCompact = true)
        assertEquals(Intent.Ignore,
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = notification()), p))
    }

    @Test
    fun alwaysCompactNeverShowsQuickActions() {
        val p = defaultPrefs.copy(alwaysCompact = true)
        assertEquals(Intent.Ignore, resolve(context(GestureAction.SHOW_QUICK_ACTIONS), p))
        assertEquals(Intent.Ignore, resolve(context(GestureAction.OPEN_INTERACTIVE), p))
    }

    // ---------------------------------------------------------------- expand / collapse

    @Test
    fun tapExpandsAndCollapses() {
        assertEquals(Intent.Expand(null), resolve(context(GestureAction.EXPAND_OR_COLLAPSE)))
        assertEquals(Intent.Collapse,
            resolve(context(GestureAction.EXPAND_OR_COLLAPSE, state = IslandDisplayState.EXPANDED)))
        assertEquals(Intent.Collapse,
            resolve(context(GestureAction.EXPAND_OR_COLLAPSE, state = IslandDisplayState.INTERACTIVE)))
    }

    @Test
    fun expandingANotificationHoldsItsKey() {
        val n = notification(key = "abc")
        assertEquals(Intent.Expand("abc"),
            resolve(context(GestureAction.EXPAND_OR_COLLAPSE, primary = n)))
    }

    @Test
    fun expandingKeepsAnAlreadyHeldKey() {
        assertEquals(Intent.Expand("held"),
            resolve(context(GestureAction.EXPAND_OR_COLLAPSE, primary = music(), held = "held")))
    }

    // ---------------------------------------------------------------- interactive

    @Test
    fun doubleTappingMusicOpensTheNowPlayingFace() {
        assertEquals(Intent.OpenInteractive(openReplyComposer = false),
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = music())))
    }

    @Test
    fun doubleTappingOpenMusicClosesIt() {
        assertEquals(Intent.Collapse,
            resolve(context(GestureAction.OPEN_INTERACTIVE, state = IslandDisplayState.INTERACTIVE, primary = music())))
    }

    @Test
    fun doubleTappingANotificationOpensTheComposer() {
        assertEquals(Intent.OpenInteractive(openReplyComposer = true),
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = notification())))
    }

    @Test
    fun noComposerWhenReplyIsDisabled () {
        val noReply = notification(reply = false)
        assertEquals(Intent.OpenInteractive(openReplyComposer = false),
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = noReply)))
    }

    @Test
    fun noComposerWhenTheSettingIsOff() {
        val p = defaultPrefs.copy(inlineReplyEnabled = false)
        assertEquals(Intent.OpenInteractive(openReplyComposer = false),
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = notification()), p))
    }

    @Test
    fun noComposerForARedactedMessage() {
        // the whole point of the veil is that there is nothing to reply to
        assertEquals(Intent.OpenInteractive(openReplyComposer = false),
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = notification(redacted = true))))
    }

    @Test
    fun noComposerWhenContentIsAlwaysHidden() {
        val p = defaultPrefs.copy(privacyMode = PrivacyMode.ALWAYS_HIDE_CONTENT)
        assertEquals(Intent.OpenInteractive(openReplyComposer = false),
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = notification()), p))
    }

    @Test
    fun doubleTappingAnEmptyIslandTogglesQuickActions() {
        assertEquals(Intent.ShowQuickActions(true),
            resolve(context(GestureAction.OPEN_INTERACTIVE)))
        assertEquals(Intent.Collapse,
            resolve(context(GestureAction.OPEN_INTERACTIVE, quickActions = true)))
    }

    @Test
    fun doubleTappingACallOpensQuickActions() {
        assertEquals(Intent.ShowQuickActions(true),
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = call())))
    }

    // ---------------------------------------------------------------- quick actions

    @Test
    fun longPressTogglesQuickActions() {
        assertEquals(Intent.ShowQuickActions(true), resolve(context(GestureAction.SHOW_QUICK_ACTIONS)))
        assertEquals(Intent.Collapse,
            resolve(context(GestureAction.SHOW_QUICK_ACTIONS, quickActions = true)))
    }

    @Test
    fun quickActionsCanBeTurnedOff() {
        val p = defaultPrefs.copy(quickActionsEnabled = false)
        assertEquals("a user who removed every quick action should not get an empty panel",
            Intent.Ignore, resolve(context(GestureAction.SHOW_QUICK_ACTIONS), p))
    }

    // ---------------------------------------------------------------- media

    @Test
    fun theMediaGesturesNeedMusic() {
        assertEquals(Intent.Acknowledge, resolve(context(GestureAction.MEDIA_PLAY_PAUSE)))
        assertEquals(Intent.Acknowledge, resolve(context(GestureAction.MEDIA_PLAY_PAUSE, primary = call())))
        assertEquals(Intent.TogglePlayback,
            resolve(context(GestureAction.MEDIA_PLAY_PAUSE, primary = music())))
    }

    @Test
    fun skippingTracksOnMusic() {
        assertEquals(Intent.NextTrack, resolve(context(GestureAction.MEDIA_NEXT, primary = music())))
        assertEquals(Intent.PreviousTrack, resolve(context(GestureAction.MEDIA_PREVIOUS, primary = music())))
    }

    @Test
    fun onAStackOfNotificationsTheMediaGesturesPageThem() {
        val c = context(GestureAction.MEDIA_NEXT, primary = notification(), noteCount = 3)
        assertEquals(Intent.StepNotifications(+1), resolve(c))
        val back = context(GestureAction.MEDIA_PREVIOUS, primary = notification(), noteCount = 3)
        assertEquals(Intent.StepNotifications(-1), resolve(back))
    }

    @Test
    fun onASingleNotificationTheMediaGesturesDismissIt() {
        // this is the only one-gesture way to clear a notification
        assertEquals(Intent.DismissTransient,
            resolve(context(GestureAction.MEDIA_NEXT, primary = notification(), noteCount = 1)))
        assertEquals(Intent.DismissTransient,
            resolve(context(GestureAction.MEDIA_PREVIOUS, primary = notification(), noteCount = 1)))
    }

    @Test
    fun anExpandedSingleNotificationIsNotDismissedByASwipe() {
        assertEquals("the user is reading it", Intent.Acknowledge,
            resolve(context(GestureAction.MEDIA_NEXT, state = IslandDisplayState.EXPANDED,
                primary = notification(), noteCount = 1)))
    }

    @Test
    fun aBatteryCardIsDismissedByASwipeWhenCompact() {
        val battery = IslandActivity.Battery(
            percentage = 15, isCharging = false, isFull = false, plugType = PlugType.NONE,
            temperatureTenthsC = 300, voltageMv = 3_800, chargingWatts = null,
            isLowBattery = true, alertUntilElapsedMs = 60_000L
        )
        assertEquals(Intent.DismissTransient,
            resolve(context(GestureAction.MEDIA_NEXT, primary = battery)))
    }

    @Test
    fun aBatteryCardCyclesWhenExpandedAndThereIsSomethingElse() {
        val battery = IslandActivity.Battery(
            percentage = 15, isCharging = false, isFull = false, plugType = PlugType.NONE,
            temperatureTenthsC = 300, voltageMv = 3_800, chargingWatts = null,
            isLowBattery = true, alertUntilElapsedMs = 60_000L
        )
        assertEquals(Intent.StepActivity(+1),
            resolve(context(GestureAction.MEDIA_NEXT, state = IslandDisplayState.EXPANDED,
                primary = battery, activeCount = 2)))
    }

    @Test
    fun anEmptyIslandDoesNotConsumeASkip() {
        assertEquals(Intent.Acknowledge, resolve(context(GestureAction.MEDIA_NEXT)))
    }

    // ---------------------------------------------------------------- cycling

    @Test
    fun switchingNeedsSomethingToSwitchTo() {
        assertEquals(Intent.StepActivity(+1),
            resolve(context(GestureAction.SWITCH_ACTIVITY, activeCount = 2)))
    }

    @Test
    fun switchingWithOneActivityIsIgnoredRatherThanAcknowledged() {
        // ticking here teaches the user that the gesture works, then does nothing
        assertEquals(Intent.Ignore, resolve(context(GestureAction.SWITCH_ACTIVITY, activeCount = 1)))
        assertFalse(GestureIntent.producesHaptic(Intent.Ignore))
    }

    @Test
    fun switchingIsOffWhenMultiIslandIsOff() {
        val p = defaultPrefs.copy(multiIslandEnabled = false)
        assertEquals(Intent.Ignore,
            resolve(context(GestureAction.SWITCH_ACTIVITY, activeCount = 3), p))
    }

    @Test
    fun aCyclingGestureOnAnUnknownActivityFallsBackToAcknowledging() {
        val p = defaultPrefs.copy(multiIslandEnabled = false)
        assertEquals(Intent.Acknowledge, resolve(context(GestureAction.MEDIA_NEXT), p))
    }

    // ---------------------------------------------------------------- notifications and dismissal

    @Test
    fun swipeDownOnANotificationOpensTheSystemStack() {
        assertEquals(Intent.ExpandNotifications("n1"),
            resolve(context(GestureAction.EXPAND_NOTIFICATIONS, primary = notification())))
    }

    @Test
    fun swipeDownOnAnEmptyIslandShowsQuickActions() {
        assertEquals(Intent.ShowQuickActions(true),
            resolve(context(GestureAction.EXPAND_NOTIFICATIONS)))
    }

    @Test
    fun swipeDownOnAnythingElseCollapses() {
        assertEquals(Intent.Collapse,
            resolve(context(GestureAction.EXPAND_NOTIFICATIONS, primary = music())))
    }

    @Test
    fun swipeUpCollapsesWhenOpenAndDismissesWhenCompact() {
        assertEquals(Intent.Collapse,
            resolve(context(GestureAction.DISMISS_OR_COLLAPSE, state = IslandDisplayState.EXPANDED)))
        assertEquals(Intent.DismissTransient,
            resolve(context(GestureAction.DISMISS_OR_COLLAPSE, state = IslandDisplayState.COMPACT)))
    }

    @Test
    fun theNoneActionDoesNothingAtAll() {
        assertEquals(Intent.Ignore, resolve(context(GestureAction.NONE)))
        assertFalse(GestureIntent.producesHaptic(Intent.Ignore))
        assertFalse(GestureIntent.countsAsInteraction(Intent.Ignore))
    }

    @Test
    fun hidingTemporarilyAlwaysWorks() {
        assertEquals(Intent.HideTemporarily, resolve(context(GestureAction.HIDE_TEMPORARILY)))
    }

    @Test
    fun openingTheSourceAppNeedsAprimary() {
        assertEquals(Intent.OpenSourceApp,
            resolve(context(GestureAction.OPEN_SOURCE_APP, primary = notification())))
        assertEquals(Intent.Acknowledge, resolve(context(GestureAction.OPEN_SOURCE_APP)))
    }

    // ---------------------------------------------------------------- pocket touches

    @Test
    fun aPocketTouchDoesNotOpenAnythingWhenContentIsAlwaysHidden() {
        val p = defaultPrefs.copy(privacyMode = PrivacyMode.ALWAYS_HIDE_CONTENT)
        assertEquals(Intent.Ignore,
            resolve(context(GestureAction.OPEN_INTERACTIVE, primary = music(), locked = true), p))
        assertEquals(Intent.Ignore,
            resolve(context(GestureAction.MEDIA_PLAY_PAUSE, primary = music(), locked = true), p))
    }

    @Test
    fun aPocketTouchCanStillDismissAndHide() {
        val p = defaultPrefs.copy(privacyMode = PrivacyMode.ALWAYS_HIDE_CONTENT)
        assertEquals(Intent.DismissTransient,
            resolve(context(GestureAction.DISMISS_OR_COLLAPSE, locked = true), p))
        assertEquals(Intent.HideTemporarily,
            resolve(context(GestureAction.HIDE_TEMPORARILY, locked = true), p))
        assertEquals("collapsing is always safe", Intent.Expand(null),
            resolve(context(GestureAction.EXPAND_OR_COLLAPSE, locked = true), p))
    }

    @Test
    fun anUnlockedPhoneIsNeverTreatedAsAPocketTouch() {
        val p = defaultPrefs.copy(privacyMode = PrivacyMode.ALWAYS_HIDE_CONTENT)
        assertEquals(Intent.TogglePlayback,
            resolve(context(GestureAction.MEDIA_PLAY_PAUSE, primary = music(), locked = false), p))
    }

    // ---------------------------------------------------------------- total functions

    @Test
    fun everyActionResolvesForEveryScreenState() {
        // a `when` that misses a branch is a crash; this proves the table is total
        val activities = listOf<IslandActivity?>(
            null, music(), notification(), notification(redacted = true), call()
        )
        for (action in GestureAction.values()) {
            for (state in IslandDisplayState.values()) {
                for (primary in activities) {
                    for (prefs in listOf(
                        defaultPrefs,
                        defaultPrefs.copy(alwaysCompact = true),
                        defaultPrefs.copy(quickActionsEnabled = false),
                        defaultPrefs.copy(multiIslandEnabled = false),
                        defaultPrefs.copy(privacyMode = PrivacyMode.ALWAYS_HIDE_CONTENT)
                    )) {
                        val intent = resolve(context(action, state, primary, activeCount = 2), prefs)
                        assertNotNull("$action / $state / ${primary?.javaClass?.simpleName}", intent)
                    }
                }
            }
        }
    }

    @Test
    fun anIgnoredGestureNeverClaimsToBeAnInteraction() {
        val activities = listOf<IslandActivity?>(null, music(), notification(), call())
        for (action in GestureAction.values()) {
            for (primary in activities) {
                val intent = resolve(context(action, primary = primary))
                if (intent is Intent.Ignore) {
                    assertFalse("$action ignored but counted as interaction",
                        GestureIntent.countsAsInteraction(intent))
                    assertFalse(GestureIntent.producesHaptic(intent))
                }
            }
        }
    }

    // ---------------------------------------------------------------- the default map

    @Test
    fun theDefaultMapCoversEverySurface() {
        assertEquals(IslandSurface.values().size, GestureIntent.defaults.size)
        for (surface in IslandSurface.values()) {
            assertTrue("$surface has no default action", GestureIntent.defaults.containsKey(surface))
        }
    }

    @Test
    fun theDefaultMapHasNoDisabledGestures() {
        // shipping a gesture mapped to NONE is shipping a dead surface
        for ((surface, action) in GestureIntent.defaults) {
            assertNotEquals("$surface defaults to nothing", GestureAction.NONE, action)
        }
    }

    @Test
    fun theDefaultsAreTheOnesThatWereAgreed() {
        assertEquals(GestureAction.EXPAND_OR_COLLAPSE, GestureIntent.defaults[IslandSurface.TAP])
        assertEquals(GestureAction.OPEN_INTERACTIVE, GestureIntent.defaults[IslandSurface.DOUBLE_TAP])
        assertEquals(GestureAction.SHOW_QUICK_ACTIONS, GestureIntent.defaults[IslandSurface.LONG_PRESS])
        assertEquals(GestureAction.EXPAND_NOTIFICATIONS, GestureIntent.defaults[IslandSurface.SWIPE_DOWN])
        assertEquals(GestureAction.DISMISS_OR_COLLAPSE, GestureIntent.defaults[IslandSurface.SWIPE_UP])
    }

    // ---------------------------------------------------------------- known divergences

    /*
     * These three pin places where the model above and the running coordinator disagree.
     * They are written as tests rather than left as a comment so that whoever switches the
     * coordinator over to this resolver sees exactly what will change on screen. None of
     * them can be verified without a device, which is why the switch has not been made.
     */

    @Test
    fun divergence_swipeDownAlwaysOpensTheShadeInTheRuntime() {
        // the runtime calls DynovaSystemActionBridge.perform(EXPAND_NOTIFICATIONS)
        // unconditionally; the model would expand the notification in place instead.
        assertEquals("the model's answer, for the record",
            Intent.ExpandNotifications("n1"),
            resolve(context(GestureAction.EXPAND_NOTIFICATIONS, primary = notification())))
    }

    @Test
    fun divergence_hideTemporarilyDoesNotConsultTheComposerInTheRuntime() {
        // the runtime clears _replyComposerOpen unconditionally, which is arguably right:
        // hiding the island while a composer is open must not leave it open underneath
        assertEquals(Intent.HideTemporarily,
            resolve(context(GestureAction.HIDE_TEMPORARILY, composer = true)))
    }

    @Test
    fun divergence_swipeUpOnTheRuntimeConsultsTheComposerAndTheModelDoesNot() {
        // the runtime collapses when the composer is open even from a compact state,
        // because the composer makes it effectively open; the model has no such input
        assertEquals(Intent.DismissTransient,
            resolve(context(GestureAction.DISMISS_OR_COLLAPSE, composer = true)))
    }
}
