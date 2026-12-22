package com.dynova.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.DynovaSystemActionBridge
import com.dynova.core.HapticEngine
import com.dynova.domain.engine.PlaybackPositionCalculator
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.forIslandRendering
import com.dynova.domain.model.focusActiveAt
import com.dynova.domain.model.activeMovieDurationMinutes
import com.dynova.domain.model.isTimerModeEnabled
import com.dynova.domain.model.GestureAction
import com.dynova.domain.engine.IslandDragPolicy
import com.dynova.domain.engine.IslandTimingPolicy
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.MediaCapabilities
import com.dynova.domain.model.MediaCustomActionItem
import com.dynova.domain.model.MediaCustomActionKind
import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.MultiIslandStyle
import com.dynova.domain.model.NotificationActionItem
import com.dynova.domain.model.PlaybackStatus
import com.dynova.domain.model.PlugType
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.model.TimerMode
import com.dynova.domain.repository.BatteryConnectivityContract
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.DiagnosticsLogger
import com.dynova.domain.repository.MediaEngineContract
import com.dynova.domain.repository.NotificationEngineContract
import com.dynova.domain.repository.QuickActionController
import com.dynova.domain.repository.SettingsRepository
import com.dynova.domain.repository.TimerEngineContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.round

/** A loop belongs to one MediaSession and track; it is cleared on track/session change. */
data class MusicLoopState(
    val sessionKey: String,
    val trackSignature: String,
    val startMs: Long,
    val endMs: Long? = null,
    val enabled: Boolean = false
)

enum class TestScenario {
    MUSIC,
    INCOMING_CALL,
    OTP_SMS,
    NOTIFICATION,
    VOLUME_HUD,
    FOCUS_DND,
    RINGER_SILENT,
    FLASHLIGHT,
    TIMER,
    CHARGING,
    HEADPHONES,
    MULTI_ISLAND
}

/**
 * Authoritative DYNOVA v4.0 Dynamic Island Coordinator.
 *
 * Key upgrades over v3.0:
 * 1. Exact one-shot expiry timer (`expiryWakeJob`) driven by `presentation.nextExpiryElapsedMs` —
 *    every transient notification, ringer switch, charger plug, and headset pill dissolves at the
 *    exact millisecond with ZERO polling and ZERO stuck overlays.
 * 2. Live persistent Flashlight Dynamic Island activity (`FLASHLIGHT_ON`) with 1-tap toggle right
 *    on the capsule, mirroring iOS 18's live Torch island.
 * 3. First-class Inline Quick Reply (`replyComposerOpen`, `onSendInlineReply`), 1-tap OTP Copy
 *    (`onCopyOtpCode`, `lastCopiedOtp`), and native Notification Action Chips (`onNotificationAction`).
 * 4. Automatic call expansion on incoming ring, collapsing seamlessly to a compact call chronometer
 *    pill once answered.
 * 5. Rich procedural studio album-cover artwork for Test Mode (`MUSIC` & `MULTI_ISLAND`) so users
 *    experience real album accent color, waveform tint, and AGSL ambient glow immediately.
 */
class IslandCoordinator(
    private val scope: CoroutineScope,
    val clock: ClockProvider,
    val settingsRepository: SettingsRepository,
    val mediaEngine: MediaEngineContract,
    val notificationEngine: NotificationEngineContract,
    val timerEngine: TimerEngineContract,
    val batteryMonitor: BatteryConnectivityContract,
    val quickActionController: QuickActionController,
    val artworkCache: ArtworkMemoryCache,
    val hapticEngine: HapticEngine,
    val diagnostics: DiagnosticsLogger
) {
    private val priorityEngine = SmartPriorityEngine()
    private val _musicLoop = MutableStateFlow<MusicLoopState?>(null)
    val musicLoop: StateFlow<MusicLoopState?> = _musicLoop.asStateFlow()

    fun markMusicLoopStart() {
        val music = mediaEngine.activeMusic.value ?: return
        if (!music.capabilities.canSeek || !music.isDurationKnown) return
        val position = PlaybackPositionCalculator.compute(music, clock.elapsedRealtime()).currentPositionMs
        _musicLoop.value = MusicLoopState(music.sessionKey, music.trackSignature, position)
    }

    /** Returns false if there is no matching start or if the span is under 250ms. */
    fun markMusicLoopEnd(): Boolean {
        val music = mediaEngine.activeMusic.value ?: return false
        val loop = _musicLoop.value ?: return false
        if (loop.sessionKey != music.sessionKey || loop.trackSignature != music.trackSignature ||
            !music.capabilities.canSeek || !music.isDurationKnown) return false
        val position = PlaybackPositionCalculator.compute(music, clock.elapsedRealtime()).currentPositionMs
        if (position - loop.startMs < 250L) return false
        _musicLoop.value = loop.copy(endMs = position, enabled = true)
        return true
    }

    fun toggleMusicLoop() {
        val loop = _musicLoop.value ?: return
        if (loop.endMs != null) _musicLoop.value = loop.copy(enabled = !loop.enabled)
    }

    fun clearMusicLoop() { _musicLoop.value = null }

    private val requestedState = MutableStateFlow(IslandDisplayState.COMPACT)
    // Large continues to use the existing expanded safety/IME machinery. The compact
    // variant is independent so the W1 window anchor never moves horizontally.
    private val _smallCapsule = MutableStateFlow(true)
    val smallCapsule: StateFlow<Boolean> = _smallCapsule.asStateFlow()
    private val showQuickActions = MutableStateFlow(false)
    private val cycleIndex = MutableStateFlow(0)
    private val edgeGlowToken = MutableStateFlow(0L)
    private val expiryPulseTick = MutableStateFlow(0L)
    private val testActivities = MutableStateFlow<List<IslandActivity>>(emptyList())

    private val _activeTestScenario = MutableStateFlow<TestScenario?>(null)
    val activeTestScenario: StateFlow<TestScenario?> = _activeTestScenario.asStateFlow()

    private val _replyComposerOpen = MutableStateFlow(false)
    val replyComposerOpen: StateFlow<Boolean> = _replyComposerOpen.asStateFlow()

    private val _lastCopiedOtp = MutableStateFlow<String?>(null)
    val lastCopiedOtp: StateFlow<String?> = _lastCopiedOtp.asStateFlow()

    private val _lastSentReplyPreview = MutableStateFlow<String?>(null)
    val lastSentReplyPreview: StateFlow<String?> = _lastSentReplyPreview.asStateFlow()

    private val _isCinemaRunning = MutableStateFlow(false)
    val isCinemaRunning: StateFlow<Boolean> = _isCinemaRunning.asStateFlow()

    private val _mediaVolumePercent = MutableStateFlow(mediaEngine.getMediaVolumePercent())
    val mediaVolumePercent: StateFlow<Int> = _mediaVolumePercent.asStateFlow()
    private val _sampleMusicVolumePercent = MutableStateFlow(65)
    val sampleMusicVolumePercent: StateFlow<Int> = _sampleMusicVolumePercent.asStateFlow()

    private val _isUserInteractingControl = MutableStateFlow(false)
    private val dismissedPausedMusicSig = MutableStateFlow<String?>(null)
    private val heldNotificationKey = MutableStateFlow<String?>(null)

    private val notificationPageIndex = MutableStateFlow(0)
    private var arrivalCounter = 0L
    private var collapseCounter = 0L

    private val _presentation = MutableStateFlow(IslandPresentation())
    val presentation: StateFlow<IslandPresentation> = _presentation.asStateFlow()

    val quickActionState: StateFlow<QuickActionState> = quickActionController.state

    private var cycleJob: Job? = null
    private var expiryWakeJob: Job? = null
    private var autoCollapseJob: Job? = null
    private var otpBadgeJob: Job? = null
    private var cinemaJob: Job? = null
    private var lastPrimaryKey: String? = null
    private var lastDisplayState: IslandDisplayState = IslandDisplayState.MINIMAL
    private var lastCallStatus: CallStatus? = null

    init {
        // Poll only while a loop is armed. MediaSession transport is asynchronous, so
        // this is an approximate loop, not sample-accurate PCM processing.
        scope.launch {
            musicLoop.collectLatest { loop ->
                if (loop == null || !loop.enabled || loop.endMs == null) return@collectLatest
                var lastSeekMs = Long.MIN_VALUE
                while (isActive) {
                    val music = mediaEngine.activeMusic.value
                    if (music == null || music.sessionKey != loop.sessionKey ||
                        music.trackSignature != loop.trackSignature || !music.capabilities.canSeek ||
                        !music.isDurationKnown) {
                        if (_musicLoop.value == loop) _musicLoop.value = null
                        break
                    }
                    val now = clock.elapsedRealtime()
                    val position = PlaybackPositionCalculator.compute(music, now).currentPositionMs
                    if (music.isPlaying && position >= loop.endMs &&
                        (lastSeekMs == Long.MIN_VALUE || now - lastSeekMs >= 250L)) {
                        lastSeekMs = now
                        mediaEngine.seekTo(loop.startMs)
                    }
                    val remaining = (loop.endMs - position).coerceAtLeast(0L)
                    delay(if (music.isPlaying) remaining.coerceIn(100L, 500L) else 500L)
                }
            }
        }
        scope.launch {
            settingsRepository.settings.collect { s ->
                hapticEngine.appHapticsEnabled = s.hapticsEnabled
                manageSmartCycle(s.forIslandRendering())
            }
        }

        // Re-evaluate only while the optional schedule is enabled; ordinary notification
        // events also re-evaluate immediately. The scheduler does not change system DND.
        scope.launch {
            settingsRepository.settings.map { it.scheduledFocusEnabled }.distinctUntilChanged().collectLatest { enabled ->
                if (enabled) while (isActive) {
                    delay(60_000L)
                    expiryPulseTick.value = expiryPulseTick.value + 1L
                }
            }
        }

        // A local movie-mode deadline is restored after process restart. No background polling.
        scope.launch {
            settingsRepository.settings.map { it.titanium.movieUntilEpochMs }.distinctUntilChanged().collectLatest { deadline ->
                if (deadline <= 0L) return@collectLatest
                while (true) {
                    val remaining = deadline - clock.currentTimeMillis()
                    if (remaining <= 0L) break
                    delay(remaining.coerceAtMost(60 * 60 * 1000L))
                }
                settingsRepository.update { current ->
                    if (current.titanium.movieUntilEpochMs == deadline)
                        current.copy(titanium = current.titanium.copy(movieUntilEpochMs = 0L)) else current
                }
            }
        }

        // A separate deadline keeps movie mode independent in the original island.
        scope.launch {
            settingsRepository.settings.map { it.legacyAdditions.movieUntilEpochMs }.distinctUntilChanged().collectLatest { deadline ->
                if (deadline <= 0L) return@collectLatest
                while (true) {
                    val remaining = deadline - clock.currentTimeMillis()
                    if (remaining <= 0L) break
                    delay(remaining.coerceAtMost(60 * 60 * 1000L))
                }
                settingsRepository.update { current ->
                    if (current.legacyAdditions.movieUntilEpochMs == deadline)
                        current.copy(legacyAdditions = current.legacyAdditions.copy(movieUntilEpochMs = 0L)) else current
                }
            }
        }

        // Expand & glow on timer completion
        scope.launch {
            timerEngine.timerCompletedToken.collect { token ->
                if (token > 0L) {
                    edgeGlowToken.value = token
                }
            }
        }

        // Collapse cleanly whenever device screen turns off so waking up always greets a tidy island
        scope.launch {
            batteryMonitor.isScreenInteractive.collect { interactive ->
                if (!interactive) {
                    autoCollapseJob?.cancel()
                    if (_replyComposerOpen.value || showQuickActions.value ||
                        requestedState.value == IslandDisplayState.EXPANDED ||
                        requestedState.value == IslandDisplayState.INTERACTIVE
                    ) {
                        _replyComposerOpen.value = false
                        showQuickActions.value = false
                        heldNotificationKey.value = null
                        requestedState.value = IslandDisplayState.COMPACT
                    }
                }
            }
        }

        val torchFlow = quickActionController.state
            .map { it.flashlightAvailable && it.flashlightOn }
            .distinctUntilChanged()

        val groupA = combine(
            settingsRepository.settings,
            combine(requestedState, _smallCapsule) { req, small -> req to small },
            showQuickActions,
            cycleIndex,
            edgeGlowToken
        ) { s, sizeState, qa, idx, glow -> GroupA(s, sizeState.first, qa, idx, glow, sizeState.second) }

        val groupB = combine(
            mediaEngine.activeMusic,
            notificationEngine.activeCall,
            timerEngine.activeTimer,
            batteryMonitor.batteryState,
            batteryMonitor.connectivityEvent
        ) { m, c, t, b, conn -> GroupB(m, c, t, b, conn) }

        val metaState = combine(
            _replyComposerOpen,
            expiryPulseTick,
            notificationPageIndex,
            dismissedPausedMusicSig,
            heldNotificationKey
        ) { reply, _, page, dismissedSig, heldNotif ->
            MetaState(reply, page, dismissedSig, heldNotif)
        }

        val groupC = combine(
            notificationEngine.activeNotifications,
            batteryMonitor.isDeviceLocked,
            testActivities,
            torchFlow,
            metaState
        ) { notifs, locked, tests, torchOn, meta ->
            GroupC(notifs, locked, tests, torchOn, meta.replyOpen, meta.notifPageIdx, meta.dismissedMusicSig, meta.heldNotifKey)
        }

        scope.launch {
            combine(groupA, groupB, groupC) { a, b, c ->
                // Clear paused-music dismiss latch as soon as playback resumes or track changes
                val activeMusic = b.music
                if (c.dismissedMusicSig != null &&
                    (activeMusic == null || activeMusic.isPlaying || activeMusic.trackSignature != c.dismissedMusicSig)
                ) {
                    dismissedPausedMusicSig.value = null
                }
                val now = clock.elapsedRealtime()
                val nowWall = clock.currentTimeMillis()
                val recentOtpItem = notificationEngine.history.value.firstOrNull { item ->
                    !item.wasRedacted &&
                        !item.otpCode.isNullOrBlank() &&
                        (nowWall - item.timestampMs) in 0L..600_000L
                }
                val liveTorch = if (c.torchOn && a.settings.forIslandRendering().flashlightActivityEnabled) {
                    IslandActivity.Connectivity(
                        eventId = "system_torch",
                        kind = ConnectivityEventKind.FLASHLIGHT_ON,
                        deviceName = null,
                        batteryPercent = null,
                        alertUntilElapsedMs = Long.MAX_VALUE,
                        isPersistentActive = true
                    )
                } else {
                    null
                }
                val islandSettings = a.settings.forIslandRendering().copy(
                    focusModeEnabled = a.settings.focusActiveAt(nowWall)
                )
                val allowedTimer = b.timer?.takeIf { timer ->
                    a.settings.isTimerModeEnabled(timer.mode)
                }
                val result = priorityEngine.arbitrate(
                    SmartPriorityEngine.ArbitrationInput(
                        settings = islandSettings,
                        requestedDisplayState = a.requestedState,
                        showQuickActions = a.showQuickActions,
                        isDeviceLocked = c.isLocked,
                        nowElapsedMs = now,
                        cycleIndex = a.cycleIndex,
                        music = b.music,
                        call = b.call,
                        timer = allowedTimer,
                        battery = b.battery,
                        connectivity = b.connectivity,
                        notifications = c.notifications,
                        activeTorch = liveTorch,
                        holdExpandedForReply = c.replyOpen,
                        heldNotificationKey = c.heldNotifKey,
                        dismissedPausedMusicSig = c.dismissedMusicSig,
                        notificationPageIndex = c.notifPageIdx,
                        lastOtpCode = recentOtpItem?.otpCode,
                        lastOtpKey = recentOtpItem?.notificationKey,
                        arrivalToken = arrivalCounter,
                        collapseToken = collapseCounter,
                        testActivities = c.tests,
                        edgeGlowTriggerToken = a.glowToken
                    )
                )
                // Historical medium state is never presented to users.
                result.copy(isMediumCard = false)
            }.collect { rawNext ->
                val primary = rawNext.primaryActivity
                val newKey = primary?.activityKey
                val prevKey = lastPrimaryKey
                val prevDisplay = lastDisplayState

                // Auto-collapse reply keyboard if the target notification disappeared
                if (_replyComposerOpen.value &&
                    (primary !is IslandActivity.Notification || !primary.canInlineReply)
                ) {
                    _replyComposerOpen.value = false
                }

                // When an incoming call transitions to ACTIVE, collapse neatly into compact timer pill
                val callStatus = (primary as? IslandActivity.Call)?.callStatus
                if (lastCallStatus == CallStatus.INCOMING && callStatus != CallStatus.INCOMING &&
                    requestedState.value == IslandDisplayState.MINIMAL) {
                    requestedState.value = IslandDisplayState.COMPACT
                }
                if (lastCallStatus == CallStatus.INCOMING && callStatus == CallStatus.ACTIVE) {
                    requestedState.value = IslandDisplayState.COMPACT
                }
                lastCallStatus = callStatus

                var nextArrival = arrivalCounter
                var nextCollapse = collapseCounter

                if (newKey != null && newKey != prevKey) {
                    _smallCapsule.value = true // every new activity starts small; incoming calls are resolved separately
                    if (primary !is IslandActivity.Call && (requestedState.value == IslandDisplayState.EXPANDED ||
                            requestedState.value == IslandDisplayState.INTERACTIVE) && !showQuickActions.value) {
                        requestedState.value = IslandDisplayState.COMPACT
                    }
                    lastPrimaryKey = newKey
                    nextArrival = ++arrivalCounter
                    arrivalCounter = nextArrival
                    // Deliver liquid droplet haptic on real notification/OTP/call arrival (skip rapid volume ticks)
                    if (!rawNext.isTestModeActive &&
                        (primary is IslandActivity.Notification ||
                            primary is IslandActivity.Call ||
                            primary is IslandActivity.Battery)
                    ) {
                        hapticEngine.arrivalBloom()
                    }
                    if (rawNext.edgeGlowTriggerToken == 0L ||
                        clock.elapsedRealtime() - rawNext.edgeGlowTriggerToken > 350L
                    ) {
                        edgeGlowToken.value = clock.elapsedRealtime()
                    }
                } else if (newKey == null && prevKey != null) {
                    lastPrimaryKey = null
                    notificationPageIndex.value = 0
                    nextCollapse = ++collapseCounter
                    collapseCounter = nextCollapse
                }

                val wasOpen = prevDisplay == IslandDisplayState.EXPANDED ||
                    prevDisplay == IslandDisplayState.INTERACTIVE
                val nowCompact = rawNext.displayState == IslandDisplayState.COMPACT ||
                    rawNext.displayState == IslandDisplayState.MINIMAL ||
                    rawNext.displayState == IslandDisplayState.MULTI_ACTIVITY
                if (wasOpen && nowCompact && nextCollapse == collapseCounter && newKey == prevKey) {
                    nextCollapse = ++collapseCounter
                    collapseCounter = nextCollapse
                }
                lastDisplayState = rawNext.displayState

                val justArrived = newKey != null && newKey != prevKey
                val normalizeNewActivity = justArrived && primary !is IslandActivity.Call && !rawNext.showQuickActions &&
                    (rawNext.displayState == IslandDisplayState.EXPANDED || rawNext.displayState == IslandDisplayState.INTERACTIVE)
                val enriched = rawNext.copy(
                    displayState = if (normalizeNewActivity) IslandDisplayState.COMPACT else rawNext.displayState,
                    isMediumCard = if (justArrived) false else rawNext.isMediumCard,
                    arrivalToken = nextArrival,
                    collapseToken = nextCollapse
                )
                _presentation.value = enriched

                // Release held notification key whenever the island leaves expanded state or switches primary
                val isNowOpen = enriched.displayState == IslandDisplayState.EXPANDED ||
                    enriched.displayState == IslandDisplayState.INTERACTIVE
                if (!isNowOpen) {
                    if (heldNotificationKey.value != null) heldNotificationKey.value = null
                    // Also normalize requestedState back to COMPACT when all activities expired while expanded!
                    if (enriched.primaryActivity == null &&
                        !enriched.showQuickActions &&
                        (requestedState.value == IslandDisplayState.EXPANDED ||
                            requestedState.value == IslandDisplayState.INTERACTIVE)
                    ) {
                        requestedState.value = IslandDisplayState.COMPACT
                    }
                } else if (enriched.primaryActivity is IslandActivity.Music && !wasOpen) {
                    _mediaVolumePercent.value = mediaEngine.getMediaVolumePercent()
                }

                scheduleExactExpiryWake(enriched.nextExpiryElapsedMs)
                scheduleAutoCollapseIfNeeded(enriched)
            }
        }
    }

    private fun scheduleAutoCollapseIfNeeded(pres: IslandPresentation = _presentation.value) {
        autoCollapseJob?.cancel()
        // The policy is pure and lives in domain, where it is tested; this method only
        // schedules the coroutine it says to schedule.
        val delayMs = IslandTimingPolicy.autoCollapseDelayMs(
            presentation = pres,
            autoCollapseExpandedSeconds =
                settingsRepository.settings.value.forIslandRendering().autoCollapseExpandedSeconds,
            guard = currentAutoCollapseGuard(pres)
        )
        if (delayMs == null) {
            autoCollapseJob = null
            return
        }
        autoCollapseJob = scope.launch {
            delay(delayMs)
            if (IslandTimingPolicy.shouldStillCollapse(currentAutoCollapseGuard(_presentation.value))) {
                collapseToCompact(withHaptic = false)
            }
        }
    }

    /** Read once, both when scheduling and when the delay fires. */
    private fun currentAutoCollapseGuard(pres: IslandPresentation) = IslandTimingPolicy.AutoCollapseGuard(
        replyComposerOpen = _replyComposerOpen.value,
        userInteractingWithControl = _isUserInteractingControl.value,
        cinemaRunning = _isCinemaRunning.value,
        isTestModeActive = pres.isTestModeActive,
        incomingCall = (pres.primaryActivity as? IslandActivity.Call)?.callStatus == CallStatus.INCOMING
    )

    fun notifyUserInteraction() {
        scheduleAutoCollapseIfNeeded(_presentation.value)
    }

    fun onUserControlDragChanged(dragging: Boolean) {
        if (_isUserInteractingControl.value == dragging) return
        _isUserInteractingControl.value = dragging
        scheduleAutoCollapseIfNeeded(_presentation.value)
    }

    fun syncHardwareVolume(percent: Int) {
        _mediaVolumePercent.value = percent.coerceIn(0, 100)
    }

    fun onSetMusicVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _mediaVolumePercent.value = clamped
        notifyUserInteraction()
        mediaEngine.setMediaVolumePercent(clamped)
    }

    /** Panel actions carry their own simulation flag: a cached preview cannot write device volume. */
    fun onSetIslandMusicVolume(percent: Int, simulated: Boolean) {
        if (simulated) {
            _sampleMusicVolumePercent.value = percent.coerceIn(0, 100)
            notifyUserInteraction()
        } else onSetMusicVolume(percent)
    }

    fun collapseToCompact(withHaptic: Boolean = true) {
        autoCollapseJob?.cancel()
        _replyComposerOpen.value = false
        showQuickActions.value = false
        heldNotificationKey.value = null
        requestedState.value = if ((_presentation.value.primaryActivity as? IslandActivity.Call)?.callStatus == CallStatus.INCOMING)
            IslandDisplayState.MINIMAL else IslandDisplayState.COMPACT
        _smallCapsule.value = true
        if (withHaptic) hapticEngine.capsuleMorph()
    }

    private fun scheduleExactExpiryWake(nextExpiryMs: Long?) {
        expiryWakeJob?.cancel()
        val waitMs = IslandTimingPolicy.expiryWaitMs(nextExpiryMs, clock.elapsedRealtime())
        if (waitMs == null) {
            expiryWakeJob = null
            return
        }
        expiryWakeJob = scope.launch {
            delay(waitMs)
            expiryPulseTick.value = clock.elapsedRealtime()
        }
    }

    private fun manageSmartCycle(settings: DynovaSettings) {
        val shouldCycle = settings.islandEnabled &&
            settings.multiIslandEnabled &&
            settings.multiIslandStyle == MultiIslandStyle.SMART_CYCLE &&
            !settings.batterySaverMode
        if (shouldCycle && cycleJob?.isActive != true) {
            cycleJob = scope.launch {
                while (isActive) {
                    delay(4_500L)
                    if (batteryMonitor.isScreenInteractive.value &&
                        requestedState.value == IslandDisplayState.COMPACT &&
                        !_replyComposerOpen.value &&
                        _presentation.value.allActiveActivities.size >= 2
                    ) {
                        cycleIndex.update { it + 1 }
                    }
                }
            }
        } else if (!shouldCycle) {
            cycleJob?.cancel()
            cycleJob = null
        }
    }

    // --- Gesture Execution ---

    /** A short tap directly opens the active activity's own panel, or closes it. */
    fun onShortTap() {
        if (_replyComposerOpen.value) return
        val current = _presentation.value
        val expanded = current.displayState == IslandDisplayState.EXPANDED ||
            current.displayState == IslandDisplayState.INTERACTIVE
        if (expanded) {
            collapseToCompact(withHaptic = true)
            // Do not immediately auto-reopen a deliberately collapsed incoming call.
            if ((current.primaryActivity as? IslandActivity.Call)?.callStatus == CallStatus.INCOMING)
                requestedState.value = IslandDisplayState.MINIMAL
        } else {
            setDisplayState(IslandDisplayState.EXPANDED)
        }
    }

    fun onLongPress() = executeGesture(settingsRepository.settings.value.forIslandRendering().longPressAction)
    fun onSwipeLeft() {
        val settings = settingsRepository.settings.value
        if (settings.titanium.enabled && settings.titanium.swipeLeft == GestureAction.SWITCH_ACTIVITY) switchTitaniumActivity(1)
        else executeGesture(settings.forIslandRendering().swipeLeftAction)
    }
    fun onSwipeRight() {
        val settings = settingsRepository.settings.value
        if (settings.titanium.enabled && settings.titanium.swipeRight == GestureAction.SWITCH_ACTIVITY) switchTitaniumActivity(-1)
        else executeGesture(settings.forIslandRendering().swipeRightAction)
    }
    private fun switchTitaniumActivity(delta: Int) {
        if (_presentation.value.allActiveActivities.size < 2) return
        if (_presentation.value.displayState == IslandDisplayState.EXPANDED ||
            _presentation.value.displayState == IslandDisplayState.INTERACTIVE) collapseToCompact(false)
        notifyUserInteraction()
        cycleIndex.update { it + delta }
        hapticEngine.tick()
    }
    fun onSwipeUp() = executeGesture(settingsRepository.settings.value.forIslandRendering().swipeUpAction)

    fun onOutsideTouch() {
        val cur = _presentation.value
        if (_replyComposerOpen.value ||
            cur.displayState == IslandDisplayState.EXPANDED ||
            cur.displayState == IslandDisplayState.INTERACTIVE ||
            cur.showQuickActions
        ) {
            collapseToCompact(withHaptic = true)
            // Incoming calls auto-expand; MINIMAL prevents an outside tap immediately
            // reopening the panel and blocking the system shade.
            if ((cur.primaryActivity as? IslandActivity.Call)?.callStatus == CallStatus.INCOMING) {
                requestedState.value = IslandDisplayState.MINIMAL
            }
        }
    }

    fun onSecondaryPillTap() {
        if (_presentation.value.allActiveActivities.size >= 2) {
            _replyComposerOpen.value = false
            heldNotificationKey.value = null
            cycleIndex.update { it + 1 }
            if (!settingsRepository.settings.value.forIslandRendering().alwaysCompact) {
                requestedState.value = IslandDisplayState.EXPANDED
            }
            hapticEngine.capsuleMorph()
        }
    }

    fun setDisplayState(state: IslandDisplayState) {
        if (state == IslandDisplayState.COMPACT || state == IslandDisplayState.MINIMAL) {
            collapseToCompact(withHaptic = true)
            return
        } else if (state == IslandDisplayState.EXPANDED || state == IslandDisplayState.INTERACTIVE) {
            val primary = _presentation.value.primaryActivity
            if (primary == null) {
                quickActionController.refresh()
                showQuickActions.value = true
            } else if (primary is IslandActivity.Notification) {
                heldNotificationKey.value = primary.notificationKey
            }
        }
        requestedState.value = state
        hapticEngine.capsuleMorph()
    }

    fun applyDragDeltaDp(dxDp: Int, dyDp: Int) {
        if (!settingsRepository.settings.value.allowDragToMove) return
        scope.launch {
            settingsRepository.update { s ->
                val moved = IslandDragPolicy.applyDelta(
                    IslandDragPolicy.Offset(s.offsetXDp, s.offsetYDp), dxDp, dyDp
                )
                s.copy(offsetXDp = moved.xDp, offsetYDp = moved.yDp)
            }
        }
    }

    fun updateCapsuleOffset(newOffsetXDp: Float, newOffsetYDp: Float) {
        if (!settingsRepository.settings.value.allowDragToMove) return
        val target = IslandDragPolicy.sanitizeAbsolute(newOffsetXDp, newOffsetYDp)
        scope.launch {
            settingsRepository.update { s -> s.copy(offsetXDp = target.xDp, offsetYDp = target.yDp) }
        }
    }

    fun executeGesture(action: GestureAction) {
        val current = _presentation.value
        val settings = settingsRepository.settings.value.forIslandRendering()
        when (action) {
            GestureAction.EXPAND_OR_COLLAPSE -> {
                if (settings.alwaysCompact) {
                    hapticEngine.tick()
                    return
                }
                when (current.displayState) {
                    IslandDisplayState.EXPANDED, IslandDisplayState.INTERACTIVE -> {
                        collapseToCompact(withHaptic = true)
                        return
                    }
                    else -> {
                        val primary = current.primaryActivity
                        if (primary == null) {
                            quickActionController.refresh()
                            showQuickActions.value = true
                        } else if (primary is IslandActivity.Notification) {
                            heldNotificationKey.value = primary.notificationKey
                        }
                        requestedState.value = IslandDisplayState.EXPANDED
                    }
                }
                hapticEngine.capsuleMorph()
            }
            GestureAction.OPEN_INTERACTIVE -> {
                if (settings.alwaysCompact) return
                when (val act = current.primaryActivity) {
                    is IslandActivity.Music -> {
                        showQuickActions.value = false
                        if (current.displayState == IslandDisplayState.INTERACTIVE) {
                            collapseToCompact(withHaptic = true)
                            return
                        }
                        requestedState.value = IslandDisplayState.INTERACTIVE
                    }
                    is IslandActivity.Notification -> {
                        showQuickActions.value = false
                        heldNotificationKey.value = act.notificationKey
                        requestedState.value = IslandDisplayState.EXPANDED
                        if (act.canInlineReply && settings.inlineReplyEnabled) {
                            _replyComposerOpen.value = true
                        }
                    }
                    else -> {
                        quickActionController.refresh()
                        val nextQa = !showQuickActions.value
                        if (!nextQa) {
                            collapseToCompact(withHaptic = true)
                            return
                        }
                        showQuickActions.value = true
                        requestedState.value = IslandDisplayState.EXPANDED
                    }
                }
                hapticEngine.capsuleMorph()
            }
            GestureAction.OPEN_SOURCE_APP -> {
                hapticEngine.tick()
                openPrimarySourceApp()
            }
            GestureAction.MEDIA_PLAY_PAUSE -> {
                hapticEngine.tick()
                notifyUserInteraction()
                onMusicTogglePlayPause()
            }
            GestureAction.MEDIA_NEXT -> {
                when (val act = current.primaryActivity) {
                    is IslandActivity.Music -> {
                        hapticEngine.tick()
                        notifyUserInteraction()
                        onMusicNext()
                    }
                    is IslandActivity.Notification -> {
                        if (current.totalNotificationCount > 1) {
                            onStepNotificationPage(1)
                        } else if (current.displayState == IslandDisplayState.COMPACT) {
                            hapticEngine.tick()
                            dismissTransientPrimary()
                        }
                    }
                    is IslandActivity.Battery, is IslandActivity.Connectivity -> {
                        if (current.displayState == IslandDisplayState.COMPACT) {
                            hapticEngine.tick()
                            dismissTransientPrimary()
                        } else if (current.allActiveActivities.size >= 2) {
                            hapticEngine.tick()
                            cycleIndex.update { it + 1 }
                        }
                    }
                    else -> if (current.allActiveActivities.size >= 2) {
                        hapticEngine.tick()
                        cycleIndex.update { it + 1 }
                    }
                }
            }
            GestureAction.MEDIA_PREVIOUS -> {
                when (val act = current.primaryActivity) {
                    is IslandActivity.Music -> {
                        hapticEngine.tick()
                        notifyUserInteraction()
                        onMusicPrevious()
                    }
                    is IslandActivity.Notification -> {
                        if (current.totalNotificationCount > 1) {
                            onStepNotificationPage(-1)
                        } else if (current.displayState == IslandDisplayState.COMPACT) {
                            hapticEngine.tick()
                            dismissTransientPrimary()
                        }
                    }
                    is IslandActivity.Battery, is IslandActivity.Connectivity -> {
                        if (current.displayState == IslandDisplayState.COMPACT) {
                            hapticEngine.tick()
                            dismissTransientPrimary()
                        } else if (current.allActiveActivities.size >= 2) {
                            hapticEngine.tick()
                            cycleIndex.update { (it - 1).coerceAtLeast(0) }
                        }
                    }
                    else -> if (current.allActiveActivities.size >= 2) {
                        hapticEngine.tick()
                        cycleIndex.update { (it - 1).coerceAtLeast(0) }
                    }
                }
            }
            GestureAction.SWITCH_ACTIVITY -> {
                if (current.allActiveActivities.size >= 2) {
                    hapticEngine.tick()
                    notifyUserInteraction()
                    cycleIndex.update { it + 1 }
                }
            }
            GestureAction.SHOW_QUICK_ACTIONS -> {
                if (settings.alwaysCompact) return
                _replyComposerOpen.value = false
                quickActionController.refresh()
                val nextQa = !showQuickActions.value
                if (!nextQa) {
                    collapseToCompact(withHaptic = true)
                    return
                }
                showQuickActions.value = true
                requestedState.value = IslandDisplayState.EXPANDED
                hapticEngine.capsuleMorph()
            }
            GestureAction.EXPAND_NOTIFICATIONS -> {
                hapticEngine.tick()
                collapseToCompact(withHaptic = false)
                DynovaSystemActionBridge.perform(DynovaSystemActionBridge.SystemAction.EXPAND_NOTIFICATIONS)
            }
            GestureAction.DISMISS_OR_COLLAPSE -> {
                if (_replyComposerOpen.value ||
                    current.displayState == IslandDisplayState.EXPANDED ||
                    current.displayState == IslandDisplayState.INTERACTIVE ||
                    current.showQuickActions
                ) {
                    collapseToCompact(withHaptic = true)
                } else {
                    hapticEngine.tick()
                    dismissTransientPrimary()
                }
            }
            GestureAction.HIDE_TEMPORARILY -> {
                _replyComposerOpen.value = false
                hapticEngine.capsuleMorph()
                scope.launch { settingsRepository.update { it.copy(temporarilyHidden = true) } }
            }
            GestureAction.NONE -> Unit
        }
    }

    fun startMovieMode() = startMovieModeWithDuration(settingsRepository.settings.value.activeMovieDurationMinutes())

    fun startMovieModeWithDuration(minutes: Int) {
        val chosen = minutes.coerceIn(0, 1439)
        scope.launch {
            settingsRepository.update { current ->
                val until = if (chosen == 0) -1L else clock.currentTimeMillis() + chosen * 60_000L
                if (current.titanium.enabled)
                    current.copy(titanium = current.titanium.copy(movieDurationMinutes = chosen, movieUntilEpochMs = until))
                else current.copy(legacyAdditions = current.legacyAdditions.copy(movieDurationMinutes = chosen, movieUntilEpochMs = until))
            }
            collapseToCompact(withHaptic = false)
        }
    }

    fun stopMovieMode() {
        scope.launch {
            settingsRepository.update {
                if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(movieUntilEpochMs = 0L))
                else it.copy(legacyAdditions = it.legacyAdditions.copy(movieUntilEpochMs = 0L))
            }
        }
    }

    fun restoreHiddenIsland() {
        scope.launch {
            settingsRepository.update { it.copy(temporarilyHidden = false) }
            requestedState.value = IslandDisplayState.COMPACT
        }
    }

    // --- Media Controls ---

    fun onMusicTogglePlayPause() {
        notifyUserInteraction()
        val primary = _presentation.value.primaryActivity
        if (primary is IslandActivity.Music && primary.isTestSimulation) {
            toggleSimulatedMusic(primary)
            return
        }
        dismissedPausedMusicSig.value = null
        mediaEngine.togglePlayPause()
        pulseMusicHaptic()
    }

    fun onMusicNext() {
        notifyUserInteraction()
        val primary = _presentation.value.primaryActivity
        if (primary is IslandActivity.Music && primary.isTestSimulation) {
            stepSimulatedTrack(primary, forward = true)
            return
        }
        dismissedPausedMusicSig.value = null
        mediaEngine.skipNext()
        pulseMusicHaptic()
    }

    fun onMusicPrevious() {
        notifyUserInteraction()
        val primary = _presentation.value.primaryActivity
        if (primary is IslandActivity.Music && primary.isTestSimulation) {
            stepSimulatedTrack(primary, forward = false)
            return
        }
        dismissedPausedMusicSig.value = null
        mediaEngine.skipPrevious()
        pulseMusicHaptic()
    }

    /**
     * One haptic click on a real transport action, scaled by the user's haptic-strength setting.
     *
     * This is not beat-synced haptics: the app performs no audio analysis, so firing on a beat
     * would be a lie. It fires because *the user pressed a button*, which is honest and is what
     * the music page's haptics row describes.
     */
    private fun pulseMusicHaptic() {
        val settings = settingsRepository.settings.value
        if (!settings.hapticMusicEnabled) return
        hapticEngine.musicPulse(settings.hapticIntensity)
    }

    fun onMusicSeekFraction(fraction: Float) {
        notifyUserInteraction()
        val primary = _presentation.value.primaryActivity as? IslandActivity.Music ?: return
        val dur = primary.durationMs?.takeIf { it > 0L } ?: return
        val target = (dur * fraction.coerceIn(0f, 1f)).toLong().coerceIn(0L, dur)
        if (primary.isTestSimulation) {
            val now = clock.elapsedRealtime()
            testActivities.update { list ->
                list.map {
                    if (it is IslandActivity.Music && it.isTestSimulation) {
                        it.copy(basePositionMs = target, positionUpdateElapsedMs = now)
                    } else it
                }
            }
            return
        }
        mediaEngine.seekTo(target)
    }

    fun onSelectMusicSession(sessionKey: String) {
        notifyUserInteraction()
        dismissedPausedMusicSig.value = null
        mediaEngine.selectSession(sessionKey)
    }

    fun onDismissPausedMusic() {
        val primary = _presentation.value.primaryActivity as? IslandActivity.Music ?: return
        hapticEngine.suctionCollapse()
        if (primary.isTestSimulation) {
            stopTestMode()
            return
        }
        if (!primary.isPlaying) {
            dismissedPausedMusicSig.value = primary.trackSignature
        }
        collapseToCompact(withHaptic = false)
    }

    fun onMusicSeekBy(deltaMs: Long) {
        hapticEngine.tick()
        notifyUserInteraction()
        val primary = _presentation.value.primaryActivity as? IslandActivity.Music ?: return
        if (!primary.capabilities.canSeek) return
        val dur = primary.durationMs?.takeIf { it > 0L } ?: return
        if (primary.isTestSimulation) {
            val now = clock.elapsedRealtime()
            val cur = PlaybackPositionCalculator.compute(primary, now).currentPositionMs
            val target = (cur + deltaMs).coerceIn(0L, dur)
            testActivities.update { list ->
                list.map {
                    if (it is IslandActivity.Music && it.isTestSimulation) {
                        it.copy(basePositionMs = target, positionUpdateElapsedMs = now)
                    } else it
                }
            }
            return
        }
        mediaEngine.seekBy(deltaMs)
    }

    fun onMusicCustomAction(actionId: String) {
        hapticEngine.capsuleMorph()
        notifyUserInteraction()
        val primary = _presentation.value.primaryActivity as? IslandActivity.Music ?: return
        if (primary.isTestSimulation) {
            testActivities.update { list ->
                list.map { item ->
                    if (item is IslandActivity.Music && item.isTestSimulation) {
                        item.copy(
                            customActions = item.customActions.map { ca ->
                                if (ca.actionId == actionId) ca.copy(isActive = !ca.isActive) else ca
                            }
                        )
                    } else item
                }
            }
            return
        }
        mediaEngine.triggerCustomAction(actionId)
    }

    /**
     * Accessory facts for the panel. Delegates to the media engine, which owns the AudioManager and
     * the Bluetooth route query; this class has no context and must not grow one just for a label.
     */
    fun accessoryInfo(): com.dynova.domain.model.AccessoryInfo? = mediaEngine.getAccessoryInfo()

    fun onOpenAudioOutputSwitcher() {
        hapticEngine.tick()
        notifyUserInteraction()
        mediaEngine.openAudioOutputSwitcher()
    }

    /** System DND is a special-access operation, distinct from DYNOVA's in-app notification focus policy. */
    fun hasDndPolicyAccess(): Boolean = batteryMonitor.hasDndPolicyAccess()

    fun setDndEnabled(enabled: Boolean): Boolean {
        hapticEngine.tick()
        notifyUserInteraction()
        return batteryMonitor.setDndEnabled(enabled)
    }

    fun openDndPolicySettings(): Boolean {
        hapticEngine.tick()
        notifyUserInteraction()
        return batteryMonitor.openDndPolicySettings()
    }

    /**
     * Set the ringer to a specific mode from the island panel.
     *
     * The coordinator holds no context, so the write goes through the data-layer RINGER_STATUS
     * action, which owns AudioManager. That action cycles vibrate<->normal rather than setting an
     * absolute mode, so this cannot reach SILENT. Rather than pretend otherwise, it drives the
     * cycle and lets the real Connectivity event coming back from the audio-focus listener correct
     * the selector — the panel reflects the device, never an assumption.
     *
     * A direct absolute set needs an AudioManager handle added to the contract; that is the
     * follow-up, not a claim this method makes good on today.
     */
    fun setRingerMode(kind: ConnectivityEventKind): Boolean {
        hapticEngine.tick()
        notifyUserInteraction()
        val target = when (kind) {
            ConnectivityEventKind.RINGER_SILENT -> android.media.AudioManager.RINGER_MODE_SILENT
            ConnectivityEventKind.RINGER_VIBRATE -> android.media.AudioManager.RINGER_MODE_VIBRATE
            else -> android.media.AudioManager.RINGER_MODE_NORMAL
        }
        // A tap on the already-lit position must not toggle away from it.
        if (mediaEngine.getRingerMode() == target) return true
        val applied = mediaEngine.setRingerModeAbsolute(target)
        // The panel must reflect the device, not the tap. If the write was refused (no DND grant on
        // Android 13+ for SILENT), refresh so the selector falls back to the true mode instead of
        // showing a position the ringer is not actually in.
        quickActionController.refresh()
        if (!applied) {
            android.util.Log.w("DynovaRinger", "ringer mode $target refused; keeping device state")
        }
        return applied
    }

    fun onStepNotificationPage(delta: Int) {
        hapticEngine.tick()
        notificationPageIndex.update { it + delta }
        val nextPrimary = _presentation.value.primaryActivity as? IslandActivity.Notification
        if (nextPrimary != null &&
            (_presentation.value.displayState == IslandDisplayState.EXPANDED ||
                _presentation.value.displayState == IslandDisplayState.INTERACTIVE)
        ) {
            heldNotificationKey.value = nextPrimary.notificationKey
        }
        notifyUserInteraction()
    }

    fun onStartInstantTimer(durationMs: Long, label: String?) {
        hapticEngine.capsuleMorph()
        stopTestMode()
        showQuickActions.value = false
        timerEngine.startCountdown(durationMs, label)
        requestedState.value = IslandDisplayState.COMPACT
    }

    fun onStartInstantStopwatch(label: String?) {
        hapticEngine.capsuleMorph()
        stopTestMode()
        showQuickActions.value = false
        timerEngine.startStopwatch(label)
        requestedState.value = IslandDisplayState.COMPACT
    }

    // --- Call Controls ---

    fun onAnswerCall(): Boolean {
        hapticEngine.capsuleMorph()
        val call = _presentation.value.primaryActivity as? IslandActivity.Call ?: return false
        if (call.isTestSimulation) {
            val now = clock.elapsedRealtime()
            testActivities.update { list -> list.map {
                if (it is IslandActivity.Call) it.copy(callStatus = CallStatus.ACTIVE,
                    callStartElapsedMs = now, canAnswer = false, canEnd = true) else it
            } }
            requestedState.value = IslandDisplayState.COMPACT
            return true
        }
        // Remain in incoming state until the phone app publishes its real update.
        return notificationEngine.answerActiveCall()
    }

    fun onEndCall(): Boolean {
        hapticEngine.capsuleMorph()
        val call = _presentation.value.primaryActivity as? IslandActivity.Call ?: return false
        if (call.isTestSimulation) {
            stopTestMode()
            return true
        }
        return notificationEngine.endActiveCall()
    }

    // --- Inline Quick Reply, OTP Copy, & Notification Action Chips ---

    fun openReplyComposer() {
        hapticEngine.tick()
        val notif = _presentation.value.primaryActivity as? IslandActivity.Notification
        if (notif != null) heldNotificationKey.value = notif.notificationKey
        requestedState.value = IslandDisplayState.EXPANDED
        _replyComposerOpen.value = true
        autoCollapseJob?.cancel()
    }

    fun closeReplyComposer() {
        _replyComposerOpen.value = false
        notifyUserInteraction()
    }

    fun onSendInlineReply(notificationKey: String, replyText: String): Boolean {
        val clean = replyText.trim()
        if (clean.isEmpty()) return false
        hapticEngine.capsuleMorph()
        val notif = _presentation.value.primaryActivity as? IslandActivity.Notification
        _replyComposerOpen.value = false
        if (notif?.isTestSimulation == true) {
            _lastSentReplyPreview.value = clean
            stopTestMode()
            return true
        }
        val sent = notificationEngine.sendInlineReply(notificationKey, clean)
        if (sent) {
            _lastSentReplyPreview.value = clean
            requestedState.value = IslandDisplayState.COMPACT
        }
        return sent
    }

    fun onCopyOtpCode(notificationKey: String, code: String, simulated: Boolean = false) {
        if (code.isBlank()) return
        hapticEngine.capsuleMorph()
        val samplePresent = testActivities.value.any { activity ->
            activity is IslandActivity.Notification && activity.notificationKey == notificationKey && activity.isTestSimulation
        }
        if (simulated || samplePresent || !notificationEngine.copyOtpCode(notificationKey, code)) return
        _lastCopiedOtp.value = code
        otpBadgeJob?.cancel()
        otpBadgeJob = scope.launch {
            delay(2_400L)
            if (_lastCopiedOtp.value == code) {
                _lastCopiedOtp.value = null
            }
        }
    }

    fun onNotificationAction(notificationKey: String, actionIndex: Int) {
        hapticEngine.tick()
        val notif = _presentation.value.primaryActivity as? IslandActivity.Notification
        if (notif?.isTestSimulation == true) {
            stopTestMode()
            return
        }
        if (notificationEngine.triggerNotificationAction(notificationKey, actionIndex)) {
            _replyComposerOpen.value = false
            requestedState.value = IslandDisplayState.COMPACT
        }
    }

    fun onToggleTorch() {
        triggerQuickAction(QuickActionType.FLASHLIGHT)
    }

    fun openPrimarySourceApp() {
        _replyComposerOpen.value = false
        when (val activity = _presentation.value.primaryActivity) {
            is IslandActivity.Music -> {
                if (!activity.isTestSimulation) {
                    mediaEngine.openActivePlayerApp()
                    requestedState.value = IslandDisplayState.COMPACT
                }
            }
            is IslandActivity.Notification -> {
                if (!activity.isTestSimulation) {
                    notificationEngine.openNotification(activity.notificationKey)
                    requestedState.value = IslandDisplayState.COMPACT
                }
            }
            is IslandActivity.Call -> {
                if (!activity.isTestSimulation) {
                    notificationEngine.openActiveCall()
                    requestedState.value = IslandDisplayState.COMPACT
                }
            }
            else -> Unit
        }
    }

    fun dismissTransientPrimary() {
        _replyComposerOpen.value = false
        heldNotificationKey.value = null
        val primary = _presentation.value.primaryActivity ?: return
        if (primary.isTestSimulation) {
            stopTestMode()
            return
        }
        when (primary) {
            is IslandActivity.Notification -> notificationEngine.dismissNotification(primary.notificationKey)
            is IslandActivity.Connectivity -> {
                if (primary.kind == ConnectivityEventKind.FLASHLIGHT_ON) {
                    onToggleTorch()
                } else {
                    batteryMonitor.dismissConnectivityAlert()
                }
            }
            is IslandActivity.Battery -> batteryMonitor.dismissBatteryPulse()
            is IslandActivity.Timer -> if (primary.isFinished) timerEngine.stopAndClear()
            is IslandActivity.Music -> if (!primary.isPlaying) {
                dismissedPausedMusicSig.value = primary.trackSignature
            }
            else -> Unit
        }
        requestedState.value = IslandDisplayState.COMPACT
    }

    fun triggerQuickAction(action: QuickActionType) {
        hapticEngine.tick()
        scope.launch {
            quickActionController.execute(action)
            if (action == QuickActionType.OPEN_PLAYER ||
                action == QuickActionType.HIDE_ISLAND ||
                action == QuickActionType.LOCK_SCREEN ||
                action == QuickActionType.SCREENSHOT
            ) {
                showQuickActions.value = false
                requestedState.value = IslandDisplayState.COMPACT
            }
        }
    }

    // --- Isolated v4.0 Test Lab (never mutates real user counters or history) ---

    /** Selects a demo and size explicitly, without changing persisted live defaults. */
    fun previewTestScenario(scenario: TestScenario, size: IslandVisualSize) {
        startTestScenario(scenario)
        _smallCapsule.value = true
        requestedState.value = when {
            size == IslandVisualSize.LARGE -> IslandDisplayState.EXPANDED
            scenario == TestScenario.INCOMING_CALL -> IslandDisplayState.MINIMAL
            else -> IslandDisplayState.COMPACT
        }
    }

    fun startTestScenario(scenario: TestScenario) {
        startTestScenarioInternal(scenario, cancelCinema = true)
    }

    private fun startTestScenarioInternal(scenario: TestScenario, cancelCinema: Boolean) {
        if (cancelCinema) {
            cinemaJob?.cancel()
            cinemaJob = null
            _isCinemaRunning.value = false
        }
        val now = clock.elapsedRealtime()
        val wall = clock.currentTimeMillis()
        notificationPageIndex.value = 0
        _activeTestScenario.value = scenario
        _replyComposerOpen.value = false
        if (scenario == TestScenario.MUSIC) _sampleMusicVolumePercent.value = 65
        showQuickActions.value = false
        val isFa = settingsRepository.settings.value.language == com.dynova.domain.model.AppLanguage.PERSIAN

        val items: List<IslandActivity> = when (scenario) {
            TestScenario.MUSIC -> listOf(createTestMusic(now, trackIndex = 0))
            TestScenario.INCOMING_CALL -> listOf(
                IslandActivity.Call(
                    callKey = "test_call",
                    packageName = "com.dynova.test.phone",
                    appName = if (isFa) "تلفن · شبیه‌سازی" else "Phone · Test",
                    callerLabel = if (isFa) "آرش کاظمی" else "Aria Rostami",
                    callStatus = CallStatus.INCOMING,
                    callStartElapsedMs = null,
                    isPrivateRedacted = false,
                    canOpenCall = true,
                    canAnswer = true,
                    canEnd = true,
                    isTestSimulation = true
                )
            )
            TestScenario.OTP_SMS -> listOf(
                IslandActivity.Notification(
                    notificationKey = "test_otp",
                    packageName = "com.dynova.test.sms",
                    appName = if (isFa) "پیامک بانک · تست" else "Messages · Test",
                    title = if (isFa) "بانک سامان" else "Verification",
                    body = if (isFa) "رمز پویا خرید اینترنتی: 482915" else "Your DYNOVA security code is 482915",
                    otpCode = "482915",
                    canInlineReply = false,
                    postTimeMs = wall,
                    alertUntilElapsedMs = now + 600_000L,
                    isContentRedacted = false,
                    forceCompactOnly = false,
                    priorityBoost = true,
                    canOpen = false,
                    isTestSimulation = true
                )
            )
            TestScenario.NOTIFICATION -> listOf(
                IslandActivity.Notification(
                    notificationKey = "test_notif_1",
                    packageName = "com.dynova.test.chat",
                    appName = if (isFa) "تلگرام · تست" else "Telegram · Test",
                    title = if (isFa) "سارا محمدی" else "Sara Moradi",
                    body = if (isFa) "ساعت ۷ کافه می‌بینمت؟ مستقیم همین‌جا جواب بده ✨" else "Meeting at 7 PM? Reply right from the Island",
                    canInlineReply = true,
                    replyLabel = if (isFa) "پاسخ سریع…" else "Quick reply…",
                    actions = listOf(
                        NotificationActionItem(0, if (isFa) "خوانده شد" else "Mark Read")
                    ),
                    postTimeMs = wall,
                    alertUntilElapsedMs = now + 600_000L,
                    alertDurationMs = 8_000L,
                    isContentRedacted = false,
                    forceCompactOnly = false,
                    priorityBoost = false,
                    canOpen = false,
                    isTestSimulation = true
                ),
                IslandActivity.Notification(
                    notificationKey = "test_notif_2",
                    packageName = "com.dynova.test.work",
                    appName = if (isFa) "واتساپ · تست" else "WhatsApp · Test",
                    title = if (isFa) "امیر رضایی" else "Amir Rezaei",
                    body = if (isFa) "فایل طراحی نسخه ۵ رو فرستادم، فوق‌العاده شده!" else "Just shared the v5 studio deck — looks incredible!",
                    canInlineReply = true,
                    replyLabel = if (isFa) "پاسخ سریع…" else "Quick reply…",
                    postTimeMs = wall - 15_000L,
                    alertUntilElapsedMs = now + 600_000L,
                    alertDurationMs = 8_000L,
                    isContentRedacted = false,
                    forceCompactOnly = false,
                    priorityBoost = false,
                    canOpen = false,
                    isTestSimulation = true
                )
            )
            TestScenario.VOLUME_HUD -> listOf(
                IslandActivity.Connectivity(
                    eventId = "test_volume",
                    kind = ConnectivityEventKind.VOLUME_CHANGED,
                    deviceName = "AirPods Pro",
                    batteryPercent = 76,
                    alertUntilElapsedMs = now + 600_000L,
                    isTestSimulation = true
                )
            )
            TestScenario.FOCUS_DND -> listOf(
                IslandActivity.Connectivity(
                    eventId = "test_dnd",
                    kind = ConnectivityEventKind.DND_ON,
                    deviceName = null,
                    batteryPercent = null,
                    alertUntilElapsedMs = now + 600_000L,
                    isTestSimulation = true
                )
            )
            TestScenario.RINGER_SILENT -> listOf(
                IslandActivity.Connectivity(
                    eventId = "test_ringer",
                    kind = ConnectivityEventKind.RINGER_SILENT,
                    deviceName = null,
                    batteryPercent = null,
                    alertUntilElapsedMs = now + 600_000L,
                    isTestSimulation = true
                )
            )
            TestScenario.FLASHLIGHT -> listOf(
                IslandActivity.Connectivity(eventId = "test_flashlight", kind = ConnectivityEventKind.FLASHLIGHT_ON,
                    deviceName = null, batteryPercent = null, alertUntilElapsedMs = now + 600_000L, isTestSimulation = true)
            )
            TestScenario.TIMER -> listOf(
                IslandActivity.Timer(
                    timerId = "test_timer",
                    mode = TimerMode.COUNTDOWN,
                    label = if (isFa) "تمرکز" else "Focus",
                    totalDurationMs = 300_000L,
                    targetElapsedMs = now + 242_000L,
                    startElapsedMs = now,
                    accumulatedMs = 242_000L,
                    isRunning = true,
                    isFinished = false,
                    isFinishingSoon = false,
                    isTestSimulation = true
                )
            )
            TestScenario.CHARGING -> listOf(
                IslandActivity.Battery(
                    percentage = 84,
                    isCharging = true,
                    isFull = false,
                    plugType = PlugType.AC,
                    temperatureTenthsC = 315,
                    voltageMv = 9100,
                    chargingWatts = 45.0f,
                    isLowBattery = false,
                    alertUntilElapsedMs = now + 600_000L,
                    isTestSimulation = true
                )
            )
            TestScenario.HEADPHONES -> listOf(
                IslandActivity.Connectivity(
                    eventId = "test_bt",
                    kind = ConnectivityEventKind.BLUETOOTH_CONNECTED,
                    deviceName = "AirPods Pro",
                    batteryPercent = 92,
                    alertUntilElapsedMs = now + 600_000L,
                    isTestSimulation = true
                )
            )
            TestScenario.MULTI_ISLAND -> listOf(
                createTestMusic(now, trackIndex = 0),
                IslandActivity.Timer(
                    timerId = "test_split_timer",
                    mode = TimerMode.COUNTDOWN,
                    label = if (isFa) "دم‌آوری" else "Brew",
                    totalDurationMs = 180_000L,
                    targetElapsedMs = now + 114_000L,
                    startElapsedMs = now,
                    accumulatedMs = 114_000L,
                    isRunning = true,
                    isFinished = false,
                    isFinishingSoon = false,
                    isTestSimulation = true
                )
            )
        }

        testActivities.value = items
        requestedState.value = when (scenario) {
            TestScenario.INCOMING_CALL -> IslandDisplayState.EXPANDED
            else -> IslandDisplayState.COMPACT
        }
        edgeGlowToken.value = now
        hapticEngine.capsuleMorph()
    }

    fun stopTestMode() {
        cinemaJob?.cancel()
        cinemaJob = null
        _isCinemaRunning.value = false
        _activeTestScenario.value = null
        _replyComposerOpen.value = false
        notificationPageIndex.value = 0
        testActivities.value = emptyList()
        requestedState.value = IslandDisplayState.COMPACT
        hapticEngine.suctionCollapse()
    }

    /**
     * Runs a choreographed 7-act live Dynamic Island Cinema Showcase (arrival bloom, expanded smart
     * reply, concert music light-show, expanded aurora player, split metaball droplet, volume HUD,
     * incoming call, and silky suction collapse back into the camera cutout).
     */
    fun toggleCinemaShowcase() {
        if (_isCinemaRunning.value) {
            stopTestMode()
            return
        }
        cinemaJob?.cancel()
        _isCinemaRunning.value = true
        cinemaJob = scope.launch {
            try {
                val acts: List<Triple<TestScenario, IslandDisplayState, Long>> = listOf(
                    Triple(TestScenario.NOTIFICATION, IslandDisplayState.COMPACT, 1_900L),
                    Triple(TestScenario.NOTIFICATION, IslandDisplayState.EXPANDED, 2_400L),
                    Triple(TestScenario.MUSIC, IslandDisplayState.COMPACT, 2_200L),
                    Triple(TestScenario.MUSIC, IslandDisplayState.EXPANDED, 2_800L),
                    Triple(TestScenario.MULTI_ISLAND, IslandDisplayState.MULTI_ACTIVITY, 2_300L),
                    Triple(TestScenario.VOLUME_HUD, IslandDisplayState.COMPACT, 1_900L),
                    Triple(TestScenario.CHARGING, IslandDisplayState.COMPACT, 2_000L),
                    Triple(TestScenario.INCOMING_CALL, IslandDisplayState.EXPANDED, 2_500L)
                )
                for ((scene, state, holdMs) in acts) {
                    if (!isActive || !_isCinemaRunning.value) break
                    startTestScenarioInternal(scene, cancelCinema = false)
                    if (state != _presentation.value.displayState) {
                        requestedState.value = state
                    }
                    delay(holdMs)
                }
            } finally {
                _isCinemaRunning.value = false
                _activeTestScenario.value = null
                testActivities.value = emptyList()
                requestedState.value = IslandDisplayState.COMPACT
            }
        }
    }

    private data class SimTrack(
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val topColor: Int,
        val bottomColor: Int,
        val accentArgb: Int,
        val secondaryArgb: Int,
        val tertiaryArgb: Int
    )

    private val simTracks = listOf(
        SimTrack(
            title = "Midnight Horizon",
            artist = "DYNOVA Acoustic Lab",
            album = "Aurora Cinema V",
            durationMs = 224_000L,
            topColor = 0xFF7B61FF.toInt(),
            bottomColor = 0xFF15192E.toInt(),
            accentArgb = 0xFFA78BFA.toInt(),
            secondaryArgb = 0xFF38BDF8.toInt(),
            tertiaryArgb = 0xFFF472B6.toInt()
        ),
        SimTrack(
            title = "Velvet Resonance",
            artist = "Kaveh Ensemble",
            album = "Tehran Nocturne",
            durationMs = 198_000L,
            topColor = 0xFFFF6B4A.toInt(),
            bottomColor = 0xFF281218.toInt(),
            accentArgb = 0xFFFF7A59.toInt(),
            secondaryArgb = 0xFFFFC145.toInt(),
            tertiaryArgb = 0xFFFB7185.toInt()
        ),
        SimTrack(
            title = "Silver Prism",
            artist = "Nordic Chamber",
            album = "Monolith Sessions",
            durationMs = 252_000L,
            topColor = 0xFF10B981.toInt(),
            bottomColor = 0xFF0B2230.toInt(),
            accentArgb = 0xFF34D399.toInt(),
            secondaryArgb = 0xFF38BDF8.toInt(),
            tertiaryArgb = 0xFFA78BFA.toInt()
        )
    )

    private fun ensureTestCoverCached(index: Int, track: SimTrack): String {
        val key = "sim_cover_v6_$index"
        if (artworkCache.getArtwork(key) != null) return key
        runCatching {
            val size = 320
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, size.toFloat(), size.toFloat(),
                    track.topColor, track.bottomColor, Shader.TileMode.CLAMP
                )
            }
            c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bg)
            val orb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    size * 0.30f, size * 0.26f, size * 0.68f,
                    intArrayOf(Color.argb(165, 255, 255, 255), Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(size * 0.30f, size * 0.26f, size * 0.68f, orb)
            val secondaryOrb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    size * 0.78f, size * 0.76f, size * 0.52f,
                    intArrayOf(
                        Color.argb(
                            135,
                            Color.red(track.secondaryArgb),
                            Color.green(track.secondaryArgb),
                            Color.blue(track.secondaryArgb)
                        ),
                        Color.TRANSPARENT
                    ),
                    null, Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(size * 0.78f, size * 0.76f, size * 0.52f, secondaryOrb)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.2f
                color = Color.argb(105, 255, 255, 255)
            }
            c.drawCircle(size * 0.5f, size * 0.5f, size * 0.30f, ring)
            c.drawCircle(size * 0.5f, size * 0.5f, size * 0.19f, ring)
            c.drawCircle(size * 0.5f, size * 0.5f, size * 0.08f, ring)
            artworkCache.putDownsampledArtwork(key, bmp, maxEdgePx = 320)
        }
        return key
    }

    private fun createTestMusic(now: Long, trackIndex: Int): IslandActivity.Music {
        val safeIdx = ((trackIndex % simTracks.size) + simTracks.size) % simTracks.size
        val t = simTracks[safeIdx]
        val artKey = ensureTestCoverCached(safeIdx, t)
        val adaptive = settingsRepository.settings.value.adaptiveAlbumAccent
        val accent = if (adaptive) t.accentArgb else null
        val secondary = if (adaptive) t.secondaryArgb else null
        val tertiary = if (adaptive) t.tertiaryArgb else null
        return IslandActivity.Music(
            sessionKey = "sim_session_$safeIdx",
            trackSignature = "sim_sig_$safeIdx",
            packageName = "com.dynova.test.music",
            appName = "DYNOVA Studio",
            title = t.title,
            artist = t.artist,
            album = t.album,
            artworkCacheKey = artKey,
            accentColorArgb = accent,
            secondaryAccentArgb = secondary,
            tertiaryAccentArgb = tertiary,
            durationMs = t.durationMs,
            basePositionMs = 68_000L,
            positionUpdateElapsedMs = now,
            playbackSpeed = 1f,
            status = PlaybackStatus.PLAYING,
            capabilities = MediaCapabilities(
                canPlay = true,
                canPause = true,
                canTogglePlayPause = true,
                canSkipNext = true,
                canSkipPrevious = true,
                canSeek = true,
                canOpenApp = false
            ),
            customActions = listOf(
                MediaCustomActionItem(
                    actionId = "sim_favorite",
                    label = "Like",
                    kind = MediaCustomActionKind.LIKE,
                    isActive = false
                ),
                MediaCustomActionItem(
                    actionId = "sim_shuffle",
                    label = "Shuffle",
                    kind = MediaCustomActionKind.SHUFFLE,
                    isActive = false
                )
            ),
            availableSessions = listOf(
                MediaSessionSummary(
                    sessionKey = "sim_session_$safeIdx",
                    packageName = "com.dynova.test.music",
                    appName = "DYNOVA Studio",
                    title = t.title,
                    artist = t.artist,
                    status = PlaybackStatus.PLAYING,
                    isPlaying = true,
                    lastActiveElapsedMs = now,
                    isSelected = true
                )
            ),
            audioRouteName = "AirPods Pro",
            isHeadphonesConnected = true,
            isTestSimulation = true
        )
    }

    private fun toggleSimulatedMusic(current: IslandActivity.Music) {
        val now = clock.elapsedRealtime()
        val pos = PlaybackPositionCalculator.compute(current, now).currentPositionMs
        val nextPlaying = !current.isPlaying
        testActivities.update { list ->
            list.map {
                if (it is IslandActivity.Music && it.isTestSimulation) {
                    it.copy(
                        basePositionMs = pos,
                        positionUpdateElapsedMs = now,
                        playbackSpeed = if (nextPlaying) 1f else 0f,
                        status = if (nextPlaying) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                        pausedSinceElapsedMs = if (nextPlaying) null else now
                    )
                } else it
            }
        }
    }

    private fun stepSimulatedTrack(current: IslandActivity.Music, forward: Boolean) {
        val curIdx = current.trackSignature.substringAfterLast('_').toIntOrNull() ?: 0
        val nextIdx = if (forward) curIdx + 1 else curIdx - 1
        val next = createTestMusic(clock.elapsedRealtime(), nextIdx)
        testActivities.update { list ->
            list.map { if (it is IslandActivity.Music && it.isTestSimulation) next else it }
        }
    }

    private data class GroupA(
        val settings: DynovaSettings,
        val requestedState: IslandDisplayState,
        val showQuickActions: Boolean,
        val cycleIndex: Int,
        val glowToken: Long,
        val small: Boolean
    )

    private data class GroupB(
        val music: IslandActivity.Music?,
        val call: IslandActivity.Call?,
        val timer: IslandActivity.Timer?,
        val battery: IslandActivity.Battery?,
        val connectivity: IslandActivity.Connectivity?
    )

    private data class MetaState(
        val replyOpen: Boolean,
        val notifPageIdx: Int,
        val dismissedMusicSig: String?,
        val heldNotifKey: String?
    )

    private data class GroupC(
        val notifications: List<IslandActivity.Notification>,
        val isLocked: Boolean,
        val tests: List<IslandActivity>,
        val torchOn: Boolean,
        val replyOpen: Boolean,
        val notifPageIdx: Int,
        val dismissedMusicSig: String?,
        val heldNotifKey: String?
    )
}
