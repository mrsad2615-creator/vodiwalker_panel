package com.dynova.testing

import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The privacy rules, tested through the public entry point.
 *
 * `applyPrivacyIfNeeded` is the only thing standing between a locked phone and the contents
 * of a message on screen. It runs on two paths — calls, which lose their caller label, and
 * notifications, which lose everything — and it is driven by a three-state setting that
 * interacts with whether the device is locked. Nothing tested it.
 *
 * The tests go through `arbitrate` rather than the private helper, because what matters is
 * what the island is actually handed, not what an internal function returns.
 */
class PrivacyRedactionTests {

    private val engine = SmartPriorityEngine()

    private fun settings(mode: PrivacyMode, lockedBehaviour: Boolean = true) = DynovaSettings(
        islandEnabled = true,
        notificationsEnabled = true,
        callsEnabled = true,
        musicEnabled = true,
        autoHideWhenIdle = true,
        privacyMode = mode,
        otpQuickCopyEnabled = lockedBehaviour,
        inlineReplyEnabled = lockedBehaviour
    )

    private fun call() = IslandActivity.Call(
        callKey = "k", packageName = "dialer", appName = "Phone", callerLabel = "Sara",
        avatarCacheKey = "avatar/sara", callStatus = CallStatus.INCOMING,
        callStartElapsedMs = 0L, isPrivateRedacted = false,
        canOpenCall = true, canAnswer = true, canEnd = true
    )

    private fun notification() = IslandActivity.Notification(
        notificationKey = "n1", packageName = "com.telegram", appName = "Telegram",
        title = "Sara", body = "The code is 482913, see you at 8",
        conversationTitle = "Family", avatarCacheKey = "avatar/sara",
        otpCode = "482913", postTimeMs = 0L, alertUntilElapsedMs = 60_000L,
        isContentRedacted = false, forceCompactOnly = false, priorityBoost = false,
        canOpen = true, canInlineReply = true
    )

    private fun run(
        s: DynovaSettings,
        locked: Boolean = false,
        call: IslandActivity.Call? = null,
        notifs: List<IslandActivity.Notification> = emptyList()
    ) = engine.arbitrate(
        SmartPriorityEngine.ArbitrationInput(
            settings = s,
            requestedDisplayState = IslandDisplayState.COMPACT,
            showQuickActions = false,
            isDeviceLocked = locked,
            nowElapsedMs = 1_000L,
            cycleIndex = 0,
            music = null, call = call, timer = null, battery = null, connectivity = null,
            notifications = notifs
        )
    )

    // ---------------------------------------------------------------- calls

    @Test
    fun anUnlockedPhoneShowsWhoseCalling() {
        val p = run(settings(PrivacyMode.LOCKSCREEN_ONLY), locked = false, call = call())
        val c = p.primaryActivity as IslandActivity.Call
        assertEquals("the caller's name is shown when the phone is unlocked", "Sara", c.callerLabel)
        assertFalse("and not marked private", c.isPrivateRedacted)
        assertEquals("the avatar is kept", "avatar/sara", c.avatarCacheKey)
    }

    @Test
    fun aLockedPhoneHidesTheCallerWithLockscreenOnly() {
        val p = run(settings(PrivacyMode.LOCKSCREEN_ONLY), locked = true, call = call())
        val c = p.primaryActivity as IslandActivity.Call
        assertNull("the caller's name must not appear on a locked screen", c.callerLabel)
        assertNull("nor the avatar", c.avatarCacheKey)
        assertTrue("and the UI is told it is redacted", c.isPrivateRedacted)
        assertTrue("the call itself still appears", p.displayState != IslandDisplayState.HIDDEN)
    }

    @Test
    fun alwaysHideHidesTheCallerEvenWhenUnlocked() {
        val p = run(settings(PrivacyMode.ALWAYS_HIDE_CONTENT), locked = false, call = call())
        val c = p.primaryActivity as IslandActivity.Call
        assertNull("ALWAYS_HIDE_CONTENT ignores the lock state", c.callerLabel)
        assertTrue(c.isPrivateRedacted)
    }

    @Test
    fun privacyOffShowsEverything() {
        val p = run(settings(PrivacyMode.OFF), locked = true, call = call())
        val c = p.primaryActivity as IslandActivity.Call
        assertEquals("privacy off means nothing is hidden, even locked", "Sara", c.callerLabel)
    }

    // ---------------------------------------------------------------- notifications

    @Test
    fun aLockedNotificationLosesEveryField() {
        val p = run(settings(PrivacyMode.LOCKSCREEN_ONLY), locked = true, notifs = listOf(notification()))
        val n = p.primaryActivity as IslandActivity.Notification
        assertNull("the sender's name is content", n.title)
        assertNull("so is the message body", n.body)
        assertNull("so is the conversation name", n.conversationTitle)
        assertNull("so is the avatar", n.avatarCacheKey)
        assertNull("so is the code inside it", n.otpCode)
        assertFalse("and there is nothing to reply to", n.canInlineReply)
        assertTrue("the UI is told to draw the veil", n.isContentRedacted)
        assertTrue("actions are cleared too", n.actions.isEmpty())
    }

    @Test
    fun anUnlockedNotificationKeepsItsContent() {
        val p = run(settings(PrivacyMode.OFF), locked = false, notifs = listOf(notification()))
        val n = p.primaryActivity as IslandActivity.Notification
        assertEquals("Sara", n.title)
        assertNotNull("the body survives", n.body)
        assertEquals("the code survives", "482913", n.otpCode)
        assertTrue("inline reply is allowed", n.canInlineReply)
    }

    @Test
    fun alwaysHideStripsNotificationsWhenUnlocked() {
        val p = run(settings(PrivacyMode.ALWAYS_HIDE_CONTENT), locked = false, notifs = listOf(notification()))
        val n = p.primaryActivity as IslandActivity.Notification
        assertNull(n.title)
        assertNull(n.body)
        assertTrue(n.isContentRedacted)
    }

    @Test
    fun aNotificationAlreadyFlaggedRedactedStaysRedacted() {
        // the source app marked its own content private; unlocking must not reveal it
        val private = notification().copy(isContentRedacted = true)
        val p = run(settings(PrivacyMode.OFF), locked = false, notifs = listOf(private))
        val n = p.primaryActivity as IslandActivity.Notification
        assertNull("a source-app privacy flag is never overridden", n.body)
        assertTrue(n.isContentRedacted)
    }

    // ---------------------------------------------------------------- per-app rules

    @Test
    fun aPerAppHideContentRuleRedactsThatApp() {
        val rule = PerAppRule(packageName = "com.telegram", behavior = PerAppBehavior.STANDARD, hideContent = true)
        val s = settings(PrivacyMode.OFF).copy(perAppRules = mapOf("com.telegram" to rule))
        val p = run(s, locked = false, notifs = listOf(notification()))
        val n = p.primaryActivity as IslandActivity.Notification
        assertNull("the per-app rule wins over the global 'off'", n.body)
        assertTrue(n.isContentRedacted)
    }

    @Test
    fun aMutedAppNeverReachesTheIsland() {
        val rule = PerAppRule(packageName = "com.telegram", behavior = PerAppBehavior.MUTED)
        val s = settings(PrivacyMode.OFF).copy(perAppRules = mapOf("com.telegram" to rule))
        val p = run(s, locked = false, notifs = listOf(notification()))
        assertNull("a muted app's notification is dropped, not redacted", p.primaryActivity)
    }

    @Test
    fun anExcludedPackageIsDropped() {
        val s = settings(PrivacyMode.OFF).copy(excludedPackages = setOf("com.telegram"))
        val p = run(s, locked = false, notifs = listOf(notification()))
        assertNull("an excluded package produces nothing", p.primaryActivity)
    }

    @Test
    fun allowedOnlyModeDropsEverythingNotOnTheList() {
        val s = settings(PrivacyMode.OFF).copy(
            filterMode = NotificationFilterMode.ALLOWED_ONLY,
            allowedPackages = setOf("com.whatsapp")
        )
        val p = run(s, locked = false, notifs = listOf(notification()))
        assertNull("Telegram is not on the allow list", p.primaryActivity)
    }

    // ---------------------------------------------------------------- the last OTP

    @Test
    fun aRedactedMessageDoesNotStockpileItsCode() {
        // the engine remembers the last OTP so it can be offered later; a hidden one must not
        // be remembered, or the veil is pointless
        val p = run(settings(PrivacyMode.LOCKSCREEN_ONLY), locked = true, notifs = listOf(notification()))
        assertNull("a code from a redacted message is not kept", p.lastOtpCode)
    }
}
