package com.dynova.domain.engine

import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.MultiIslandStyle
import com.dynova.domain.model.NotificationFilterMode
import com.dynova.domain.model.PerAppBehavior
import com.dynova.domain.model.PlaybackStatus
import com.dynova.domain.model.PriorityCategory
import com.dynova.domain.model.PrivacyMode

/**
 * Authoritative Dynamic Island Reducer & Priority Arbitrator (v4.0).
 *
 * Key real-device behaviors (modeled on iOS 18 Dynamic Island & Gr4nt-cell/Indla26v):
 * 1. Incoming calls hold highest authority and auto-expand to present Answer/Decline immediately,
 *    then shrink cleanly to a compact chronometer pill when answered.
 * 2. Fresh transient events (Ringer switch, Charger plug, Headphone/BT connect, OTP/Message arrival)
 *    briefly surface ahead of ongoing Music/Stopwatch during their live alert window while keeping
 *    ongoing Music attached as the secondary metaball droplet — then smoothly return to Music.
 * 3. Computes `nextExpiryElapsedMs` deterministically so `IslandCoordinator` schedules a single
 *    exact wake-up timer (zero polling loops, zero stuck banners).
 * 4. Honors `musicPriorityBoost`, `focusModeEnabled`, `alwaysCompact`, `privacyMode`, per-app rules,
 *    and active inline-reply focus hold (`holdExpandedForReply`).
 */
class SmartPriorityEngine {

    data class ArbitrationInput(
        val settings: DynovaSettings,
        val requestedDisplayState: IslandDisplayState,
        val showQuickActions: Boolean,
        val isDeviceLocked: Boolean,
        val nowElapsedMs: Long,
        val cycleIndex: Int,
        val music: IslandActivity.Music?,
        val call: IslandActivity.Call?,
        val timer: IslandActivity.Timer?,
        val battery: IslandActivity.Battery?,
        val connectivity: IslandActivity.Connectivity?,
        val notifications: List<IslandActivity.Notification>,
        val activeTorch: IslandActivity.Connectivity? = null,
        val holdExpandedForReply: Boolean = false,
        val heldNotificationKey: String? = null,
        val dismissedPausedMusicSig: String? = null,
        val notificationPageIndex: Int = 0,
        val lastOtpCode: String? = null,
        val lastOtpKey: String? = null,
        val arrivalToken: Long = 0L,
        val collapseToken: Long = 0L,
        val testActivities: List<IslandActivity> = emptyList(),
        val edgeGlowTriggerToken: Long = 0L
    )

    fun arbitrate(input: ArbitrationInput): IslandPresentation {
        val settings = input.settings
        if (!settings.islandEnabled || settings.temporarilyHidden) {
            return IslandPresentation(
                displayState = IslandDisplayState.HIDDEN,
                isTestModeActive = input.testActivities.isNotEmpty()
            )
        }

        val candidates = mutableListOf<IslandActivity>()
        val futureExpiries = mutableListOf<Long>()
        var activeNotifIdx = 0
        var totalNotifCount = 0

        // Demos must never suppress a real incoming call or a fresh allowed notification.
        val hasLiveCall = settings.callsEnabled && input.call != null
        val hasLiveNotification = settings.notificationsEnabled && !settings.focusModeEnabled &&
            input.notifications.any { it.alertUntilElapsedMs > input.nowElapsedMs &&
                filterAndTransformNotification(it, settings, input.isDeviceLocked) != null }
        val usingTestActivities = input.testActivities.isNotEmpty() && !hasLiveCall && !hasLiveNotification
        if (usingTestActivities) {
            val mapped = input.testActivities.map { applyPrivacyIfNeeded(it, settings, input.isDeviceLocked) }
            val testNotifs = mapped.filterIsInstance<IslandActivity.Notification>()
            if (testNotifs.size > 1) {
                totalNotifCount = testNotifs.size
                activeNotifIdx = ((input.notificationPageIndex % testNotifs.size) + testNotifs.size) % testNotifs.size
                candidates.add(testNotifs[activeNotifIdx])
                candidates.addAll(mapped.filterNot { it is IslandActivity.Notification })
            } else {
                totalNotifCount = testNotifs.size
                candidates.addAll(mapped)
            }
        } else {
            // 1. Live Call
            if (settings.callsEnabled && input.call != null) {
                candidates.add(applyPrivacyIfNeeded(input.call, settings, input.isDeviceLocked))
            }

            // 2. Live Timer / Stopwatch
            if (settings.timerEnabled && input.timer != null) {
                candidates.add(input.timer)
            }

            // 3. Live Music (with v6.0 automatic paused-session sleep & instant dismiss)
            if (settings.musicEnabled && input.music != null) {
                val m = input.music
                val isUserExpanded = input.requestedDisplayState == IslandDisplayState.EXPANDED ||
                    input.requestedDisplayState == IslandDisplayState.INTERACTIVE
                val isActivelyPlaying = m.status == PlaybackStatus.PLAYING ||
                    m.status == PlaybackStatus.BUFFERING
                val isPausedAllowed = if (m.status == PlaybackStatus.PAUSED) {
                    val dismissedByUser = input.dismissedPausedMusicSig != null &&
                        input.dismissedPausedMusicSig == m.trackSignature
                    if (dismissedByUser) {
                        false
                    } else {
                        val timeoutSec = settings.pausedMusicTimeoutSeconds
                        val pausedAt = m.pausedSinceElapsedMs
                        if (timeoutSec <= 0 || pausedAt == null || isUserExpanded) {
                            true
                        } else {
                            val sleepAt = pausedAt + timeoutSec.coerceIn(10, 600) * 1_000L
                            if (input.nowElapsedMs < sleepAt) {
                                futureExpiries.add(sleepAt)
                                true
                            } else {
                                false
                            }
                        }
                    }
                } else {
                    false
                }
                val excluded = m.packageName in settings.excludedPackages
                val appRule = settings.perAppRules[m.packageName]
                if ((isActivelyPlaying || isPausedAllowed) &&
                    !excluded &&
                    appRule?.behavior != PerAppBehavior.MUTED
                ) {
                    candidates.add(m)
                }
            }

            // 4. Connectivity / Ringer / Volume HUD / DND Focus pulse
            val conn = input.connectivity
            val isPanelOpen = input.requestedDisplayState == IslandDisplayState.EXPANDED ||
                input.requestedDisplayState == IslandDisplayState.INTERACTIVE
            if (conn != null) {
                val allowed = when (conn.kind) {
                    ConnectivityEventKind.RINGER_SILENT,
                    ConnectivityEventKind.RINGER_VIBRATE,
                    ConnectivityEventKind.RINGER_NORMAL -> settings.ringerAlertsEnabled
                    ConnectivityEventKind.VOLUME_CHANGED -> {
                        // Never hijack an already-open Music/Call/Notification expanded card with Volume HUD!
                        val musicAlreadyOpen = isPanelOpen && candidates.any {
                            it is IslandActivity.Music || it is IslandActivity.Call
                        }
                        settings.volumeHudEnabled && !musicAlreadyOpen
                    }
                    ConnectivityEventKind.DND_ON,
                    ConnectivityEventKind.DND_OFF -> settings.dndAlertsEnabled
                    else -> settings.connectivityAlertsEnabled
                }
                if (allowed && (conn.isPersistentActive || input.nowElapsedMs < conn.alertUntilElapsedMs)) {
                    candidates.add(conn)
                    if (!conn.isPersistentActive) {
                        futureExpiries.add(conn.alertUntilElapsedMs)
                    }
                }
            }

            // 5. Persistent live Flashlight (Torch) activity
            val torch = input.activeTorch
            if (settings.flashlightActivityEnabled && torch != null &&
                torch.kind == ConnectivityEventKind.FLASHLIGHT_ON
            ) {
                candidates.add(torch)
            }

            // 6. Battery plug/unplug pulse or transient low-battery alert (NEVER stays stuck forever!)
            if (settings.batteryAlertsEnabled && input.battery != null) {
                val b = input.battery
                if (input.nowElapsedMs < b.alertUntilElapsedMs) {
                    candidates.add(b)
                    futureExpiries.add(b.alertUntilElapsedMs)
                }
            }

            // 7. Live Notifications (respecting Focus Mode, privacy, expanded reading hold, and inline reply)
            if (settings.notificationsEnabled && (!settings.focusModeEnabled || input.holdExpandedForReply)) {
                val eligible = input.notifications
                    .asSequence()
                    .filter { notif ->
                        input.holdExpandedForReply ||
                            (isPanelOpen && notif.notificationKey == input.heldNotificationKey) ||
                            input.nowElapsedMs < notif.alertUntilElapsedMs
                    }
                    .mapNotNull { filterAndTransformNotification(it, settings, input.isDeviceLocked) }
                    .sortedWith(
                        compareByDescending<IslandActivity.Notification> { !it.otpCode.isNullOrBlank() }
                            .thenByDescending { it.priorityBoost }
                            .thenByDescending { it.postTimeMs }
                    )
                    .toList()
                if (eligible.isNotEmpty()) {
                    totalNotifCount = eligible.size
                    activeNotifIdx = ((input.notificationPageIndex % eligible.size) + eligible.size) % eligible.size
                    val chosen = eligible[activeNotifIdx]
                    candidates.add(chosen)
                    val isHeld = input.holdExpandedForReply ||
                        (isPanelOpen && chosen.notificationKey == input.heldNotificationKey)
                    if (!isHeld && chosen.alertUntilElapsedMs > input.nowElapsedMs) {
                        futureExpiries.add(chosen.alertUntilElapsedMs)
                    }
                }
            }
        }

        val sorted = candidates.sortedBy {
            scoreActivity(it, settings, input.nowElapsedMs, input.holdExpandedForReply, input.heldNotificationKey)
        }
        val nextExpiry = futureExpiries.minOrNull()

        if (sorted.isEmpty()) {
            val idleDisplay = when {
                input.showQuickActions && !settings.alwaysCompact -> IslandDisplayState.EXPANDED
                input.requestedDisplayState == IslandDisplayState.HIDDEN -> IslandDisplayState.HIDDEN
                settings.autoHideWhenIdle -> IslandDisplayState.HIDDEN
                else -> IslandDisplayState.MINIMAL
            }
            return IslandPresentation(
                displayState = idleDisplay,
                primaryActivity = null,
                secondaryActivity = null,
                allActiveActivities = emptyList(),
                showQuickActions = input.showQuickActions && !settings.alwaysCompact,
                edgeGlowTriggerToken = input.edgeGlowTriggerToken,
                arrivalToken = input.arrivalToken,
                collapseToken = input.collapseToken,
                lastOtpCode = if (!settings.notificationsEnabled || settings.privacyMode == PrivacyMode.ALWAYS_HIDE_CONTENT || (input.isDeviceLocked && settings.privacyMode != PrivacyMode.OFF)) null else input.lastOtpCode,
                lastOtpKey = input.lastOtpKey,
                nextExpiryElapsedMs = null,
                isTestModeActive = usingTestActivities
            )
        }

        val hasMultiple = sorted.size >= 2 && settings.multiIslandEnabled
        val primary: IslandActivity
        val secondary: IslandActivity?

        if (hasMultiple &&
            settings.multiIslandStyle == MultiIslandStyle.SMART_CYCLE &&
            (input.requestedDisplayState == IslandDisplayState.COMPACT || settings.titanium.enabled) &&
            !input.holdExpandedForReply
        ) {
            val ringing = (sorted.firstOrNull() as? IslandActivity.Call)?.callStatus == CallStatus.INCOMING
            val safeIndex = if (settings.titanium.enabled && ringing) 0
                else ((input.cycleIndex % sorted.size) + sorted.size) % sorted.size
            primary = sorted[safeIndex]
            secondary = sorted[(safeIndex + 1) % sorted.size]
        } else {
            primary = sorted[0]
            secondary = if (hasMultiple) sorted[1] else null
        }

        val forceCompact = settings.alwaysCompact ||
            (primary is IslandActivity.Notification && primary.forceCompactOnly) ||
            (primary is IslandActivity.Music &&
                settings.perAppRules[primary.packageName]?.behavior == PerAppBehavior.COMPACT_ONLY)

        val autoExpandCall = settings.autoExpandIncomingCall &&
            !forceCompact &&
            primary is IslandActivity.Call &&
            primary.callStatus == CallStatus.INCOMING &&
            input.requestedDisplayState != IslandDisplayState.MINIMAL

        val resolvedState = when {
            input.requestedDisplayState == IslandDisplayState.HIDDEN -> IslandDisplayState.HIDDEN
            input.holdExpandedForReply && !forceCompact -> IslandDisplayState.EXPANDED
            autoExpandCall -> IslandDisplayState.EXPANDED
            forceCompact -> if (hasMultiple && settings.multiIslandStyle == MultiIslandStyle.SPLIT_CAPSULE) {
                IslandDisplayState.MULTI_ACTIVITY
            } else {
                IslandDisplayState.COMPACT
            }
            input.showQuickActions -> IslandDisplayState.EXPANDED
            input.requestedDisplayState == IslandDisplayState.EXPANDED -> IslandDisplayState.EXPANDED
            input.requestedDisplayState == IslandDisplayState.INTERACTIVE -> IslandDisplayState.INTERACTIVE
            input.requestedDisplayState == IslandDisplayState.MINIMAL -> IslandDisplayState.MINIMAL
            hasMultiple && settings.multiIslandStyle == MultiIslandStyle.SPLIT_CAPSULE ->
                IslandDisplayState.MULTI_ACTIVITY
            else -> IslandDisplayState.COMPACT
        }

        return IslandPresentation(
            displayState = resolvedState,
            primaryActivity = primary,
            secondaryActivity = if (resolvedState == IslandDisplayState.MULTI_ACTIVITY) secondary else null,
            allActiveActivities = sorted,
            showQuickActions = input.showQuickActions && !forceCompact,
            edgeGlowTriggerToken = input.edgeGlowTriggerToken,
            arrivalToken = input.arrivalToken,
            collapseToken = input.collapseToken,
            activeNotificationIndex = activeNotifIdx,
            totalNotificationCount = totalNotifCount,
            lastOtpCode = if (!settings.notificationsEnabled || settings.privacyMode == PrivacyMode.ALWAYS_HIDE_CONTENT || (input.isDeviceLocked && settings.privacyMode != PrivacyMode.OFF)) null else input.lastOtpCode,
            lastOtpKey = input.lastOtpKey,
            nextExpiryElapsedMs = nextExpiry,
            isTestModeActive = usingTestActivities
        )
    }

    private fun scoreActivity(
        activity: IslandActivity,
        settings: DynovaSettings,
        nowElapsedMs: Long,
        holdExpandedForReply: Boolean,
        heldNotificationKey: String?
    ): Int {
        val order = settings.priorityOrder.ifEmpty { DynovaSettings.defaultPriorityOrder() }
        val baseIndex = order.indexOf(activity.category).takeIf { it >= 0 } ?: order.size
        var score = baseIndex * 100

        when (activity) {
            is IslandActivity.Call -> {
                if (activity.callStatus == CallStatus.INCOMING) score = -10_000 else score -= 180
            }
            is IslandActivity.Timer -> {
                if (activity.isFinished) score -= 420
                else if (activity.isFinishingSoon) score -= 240
            }
            is IslandActivity.Connectivity -> {
                val isInstantSystemHud = activity.kind == ConnectivityEventKind.RINGER_SILENT ||
                    activity.kind == ConnectivityEventKind.RINGER_VIBRATE ||
                    activity.kind == ConnectivityEventKind.RINGER_NORMAL ||
                    activity.kind == ConnectivityEventKind.VOLUME_CHANGED ||
                    activity.kind == ConnectivityEventKind.DND_ON ||
                    activity.kind == ConnectivityEventKind.DND_OFF
                if (isInstantSystemHud && nowElapsedMs < activity.alertUntilElapsedMs) {
                    // Brief iOS Action-Button / Volume / Focus HUD peeks cleanly ahead of music/timer
                    // (music slides into the secondary metaball droplet!) and never beats an incoming call.
                    score = 130
                } else if (!activity.isPersistentActive &&
                    nowElapsedMs < activity.alertUntilElapsedMs &&
                    !settings.musicPriorityBoost
                ) {
                    // Fresh Bluetooth/Headphone plug toast pops for a few seconds then yields to music
                    score = 150
                } else if (activity.kind == ConnectivityEventKind.FLASHLIGHT_ON) {
                    // Persistent torch sits calmly after active music/call (shows as secondary droplet if music plays!)
                    score = 340
                }
            }
            is IslandActivity.Battery -> {
                if (nowElapsedMs < activity.alertUntilElapsedMs && !settings.musicPriorityBoost) {
                    // Fresh charger plug-in surge pops cleanly for a few seconds
                    score = 145
                } else if (activity.isLowBattery && !activity.isCharging) {
                    score -= 20
                }
            }
            is IslandActivity.Music -> {
                if (activity.isPlaying) {
                    score -= if (settings.musicPriorityBoost) 160 else 25
                } else {
                    // Paused music gracefully yields to active timers, flashlight, battery, and notifications
                    score += 260
                }
                if (activity.headphonePulseToken > 0L &&
                    (nowElapsedMs - activity.headphonePulseToken) in 0L..4_000L
                ) {
                    score -= 40
                }
                if (settings.perAppRules[activity.packageName]?.behavior == PerAppBehavior.PRIORITY_BOOST) {
                    score -= 50
                }
            }
            is IslandActivity.Notification -> {
                if (holdExpandedForReply || activity.notificationKey == heldNotificationKey) {
                    score = -350
                } else if ((activity.alertUntilElapsedMs - nowElapsedMs) > 2_000L) {
                    // Fresh incoming message or OTP surfaces briefly ahead of background music,
                    // while music stays live in the split droplet; never interrupts an incoming call!
                    score = if (!activity.otpCode.isNullOrBlank() || activity.priorityBoost) 15 else 25
                } else if (activity.priorityBoost || !activity.otpCode.isNullOrBlank()) {
                    score -= 180
                }
            }
        }
        return score
    }

    private fun applyPrivacyIfNeeded(
        activity: IslandActivity,
        settings: DynovaSettings,
        isLocked: Boolean
    ): IslandActivity {
        val shouldRedact = settings.privacyMode == PrivacyMode.ALWAYS_HIDE_CONTENT ||
            (settings.privacyMode == PrivacyMode.LOCKSCREEN_ONLY && isLocked)
        return when (activity) {
            is IslandActivity.Call -> if (shouldRedact) {
                activity.copy(
                    callerLabel = null,
                    avatarCacheKey = null,
                    isPrivateRedacted = true
                )
            } else activity
            is IslandActivity.Notification -> if (shouldRedact || activity.isContentRedacted) {
                activity.copy(
                    title = null,
                    body = null,
                    conversationTitle = null,
                    avatarCacheKey = null,
                    otpCode = null,
                    canInlineReply = false,
                    actions = emptyList(),
                    isContentRedacted = true
                )
            } else activity
            else -> activity
        }
    }

    private fun filterAndTransformNotification(
        notif: IslandActivity.Notification,
        settings: DynovaSettings,
        isLocked: Boolean
    ): IslandActivity.Notification? {
        if (notif.packageName in settings.excludedPackages) return null
        if (settings.filterMode == NotificationFilterMode.ALLOWED_ONLY &&
            settings.allowedPackages.isNotEmpty() &&
            notif.packageName !in settings.allowedPackages
        ) {
            return null
        }
        val rule = settings.perAppRules[notif.packageName]
        if (rule?.behavior == PerAppBehavior.MUTED) return null

        val redact = notif.isContentRedacted ||
            rule?.hideContent == true ||
            settings.privacyMode == PrivacyMode.ALWAYS_HIDE_CONTENT ||
            (settings.privacyMode == PrivacyMode.LOCKSCREEN_ONLY && isLocked)

        return notif.copy(
            title = if (redact) null else notif.title,
            body = if (redact) null else notif.body,
            conversationTitle = if (redact) null else notif.conversationTitle,
            avatarCacheKey = if (redact) null else notif.avatarCacheKey,
            otpCode = if (redact || !settings.otpQuickCopyEnabled) null else notif.otpCode,
            canInlineReply = !redact && settings.inlineReplyEnabled && notif.canInlineReply,
            systemSmartReplies = if (redact) emptyList() else notif.systemSmartReplies,
            actions = if (redact) emptyList() else notif.actions,
            isContentRedacted = redact,
            forceCompactOnly = notif.forceCompactOnly || rule?.behavior == PerAppBehavior.COMPACT_ONLY,
            priorityBoost = notif.priorityBoost || rule?.behavior == PerAppBehavior.PRIORITY_BOOST
        )
    }
}
