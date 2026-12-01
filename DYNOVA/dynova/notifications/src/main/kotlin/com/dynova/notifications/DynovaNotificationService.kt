package com.dynova.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.IntentLauncherHelper
import com.dynova.data.NotificationHistoryStore
import com.dynova.domain.engine.OtpCodeExtractor
import com.dynova.domain.model.focusActiveAt
import com.dynova.domain.model.forIslandRendering
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.NotificationActionItem
import com.dynova.domain.model.NotificationHistoryItem
import com.dynova.domain.model.PerAppBehavior
import com.dynova.domain.model.PrivacyMode
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.DiagnosticsLogger
import com.dynova.domain.repository.NotificationEngineContract
import com.dynova.domain.repository.SettingsRepository
import com.dynova.media.DynovaMediaEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private data class ReplyHandle(
    val actionIntent: PendingIntent,
    val remoteInputs: Array<RemoteInput>,
    val label: String?,
    val suggestedChoices: List<String> = emptyList()
)

private data class CallHandles(
    val openIntent: PendingIntent?,
    val answerIntent: PendingIntent?,
    val endOrDeclineIntent: PendingIntent?
)

/**
 * DYNOVA v4.0 Notification, Inline-Reply, OTP Extractor & CallStyle Engine.
 *
 * Production real-device features:
 * - Android 12+ `CallStyle` native extras (`android.answerIntent`, `android.declineIntent`,
 *   `android.hangUpIntent`, `android.callType`, `android.callPerson`) + EN/FA/AR dialer & VoIP fallback.
 * - `MessagingStyle` conversation thread parser (extracts newest message, sender name, & contact avatar).
 * - Inline `RemoteInput` quick reply directly inside the Dynamic Island with Android 14/15 BAL opt-in
 *   and 9.5s key / 2.6s package self-reply echo suppression.
 * - On-device bilingual OTP / verification code (Ramz-e-Pooya & 2FA) detection + 1-tap sensitive copy.
 * - Native notification action buttons (up to 2 secondary actions like Mark as Read / Archive / Mute).
 * - Determinate progress bar parsing (downloads, deliveries, file transfers) + 2.2s duplicate suppression.
 * - Strictly zero network calls; bounded LRU-trimmed PendingIntent maps (zero memory leaks).
 */
class DynovaNotificationEngine(
    context: Context,
    private val listenerComponent: ComponentName,
    private val scope: CoroutineScope,
    private val clock: ClockProvider,
    private val settingsRepository: SettingsRepository,
    private val historyStore: NotificationHistoryStore,
    private val mediaEngine: DynovaMediaEngine,
    private val artworkCache: ArtworkMemoryCache,
    private val diagnostics: DiagnosticsLogger,
    private val isDeviceLockedProvider: () -> Boolean = { false },
    private val onPermissionsMightHaveChanged: () -> Unit = {}
) : NotificationEngineContract {

    private val appContext = context.applicationContext

    private val _activeNotifications = MutableStateFlow<List<IslandActivity.Notification>>(emptyList())
    override val activeNotifications: StateFlow<List<IslandActivity.Notification>> = _activeNotifications.asStateFlow()

    private val _notificationCall = MutableStateFlow<IslandActivity.Call?>(null)
    private val cellularMonitor = CellularCallMonitor(appContext)
    override val activeCall: StateFlow<IslandActivity.Call?> = combine(_notificationCall, cellularMonitor.call) { notified, cellular ->
        when {
            cellular == null -> notified
            notified?.callStatus == CallStatus.INCOMING && notified.packageName.isNotBlank() && notified.packageName == cellular.packageName ->
                notified.copy(canAnswer = notified.canAnswer || cellular.canAnswer,
                    canOpenCall = notified.canOpenCall || cellular.canOpenCall)
            else -> cellular
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init { cellularMonitor.refresh() }

    private val _listenerConnected = MutableStateFlow(false)
    override val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    override val history: StateFlow<List<NotificationHistoryItem>> = historyStore.items
    override val historyStorageStatus = historyStore.status
    override suspend fun retryHistoryLoad() { runHistoryOperation { historyStore.retryLoad() } }

    private val contentIntents = ConcurrentHashMap<String, PendingIntent>()
    private val replyHandles = ConcurrentHashMap<String, ReplyHandle>()
    private val actionIntents = ConcurrentHashMap<String, List<PendingIntent>>()
    private val callHandles = ConcurrentHashMap<String, CallHandles>()
    private val recentFingerprints = ConcurrentHashMap<String, Long>()
    private val lastProgressPostElapsed = ConcurrentHashMap<String, Long>()
    private val suppressedReplyKeys = ConcurrentHashMap<String, Long>()
    private val suppressedReplyPackages = ConcurrentHashMap<String, Long>()

    internal fun onConnected(initialNotifications: Array<StatusBarNotification>?) {
        _listenerConnected.value = true
        diagnostics.updateHealth { it.copy(notificationListenerBound = true) }
        mediaEngine.onNotificationListenerConnected()
        onPermissionsMightHaveChanged()
        diagnostics.log(
            subsystem = "Notifications",
            severity = DiagnosticSeverity.INFO,
            messageEn = "Notification Engine v4 bound (CallStyle + MessagingStyle + InlineReply + OTP)",
            messageFa = "موتور اعلان v4 متصل شد (تماس هوشمند + پاسخ سریع + استخراج خودکار رمز پویا)"
        )
        initialNotifications.orEmpty().forEach { sbn ->
            runCatching {
                val n = sbn.notification ?: return@forEach
                val ex = n.extras ?: Bundle.EMPTY
                val token = extractMediaToken(ex)
                if (isCallNotification(sbn, n, ex)) {
                    ingestCall(sbn, n, ex)
                } else if (token != null) {
                    mediaEngine.ingestNotificationMediaSession(
                        notificationKey = sbn.key,
                        packageName = sbn.packageName,
                        token = token,
                        fallbackArtwork = extractLargeBitmap(n, ex)
                    )
                } else {
                    // Catch a notification posted just before listener reconnect; do not replay
                    // the entire notification shade as a flood of old alerts.
                    val age = clock.currentTimeMillis() - sbn.postTime
                    if (sbn.postTime > 0L && age in 0L..6_000L) onPosted(sbn)
                }
            }
        }
    }

    internal fun onDisconnected() {
        _listenerConnected.value = false
        contentIntents.clear()
        replyHandles.clear()
        actionIntents.clear()
        callHandles.clear()
        recentFingerprints.clear()
        suppressedReplyKeys.clear()
        suppressedReplyPackages.clear()
        _activeNotifications.value = emptyList()
        _notificationCall.value = null
        historyStore.updateOpenability(emptySet())
        diagnostics.updateHealth { it.copy(notificationListenerBound = false) }
        mediaEngine.onNotificationListenerDisconnected()
        onPermissionsMightHaveChanged()
        diagnostics.log(
            subsystem = "Notifications",
            severity = DiagnosticSeverity.WARNING,
            messageEn = "Notification Listener unbound",
            messageFa = "اتصال سرویس اعلان قطع شد"
        )
    }

    internal fun onPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        val n = sbn.notification ?: return
        if (!NotificationRoutingPolicy.acceptForRouting(pkg, appContext.packageName, n.flags)) return
        val extras = n.extras ?: Bundle.EMPTY

        // A call notification may also carry a media token; route the call first.
        if (isCallNotification(sbn, n, extras)) {
            ingestCall(sbn, n, extras)
            return
        }

        // Engine M2: Route MediaStyle tokens straight to DynovaMediaEngine (never duplicate as chat alert)
        val token = extractMediaToken(extras)
        if (token != null) {
            mediaEngine.ingestNotificationMediaSession(
                notificationKey = sbn.key,
                packageName = pkg,
                token = token,
                fallbackArtwork = extractLargeBitmap(n, extras)
            )
            return
        }
        if (isMediaStyle(n, extras)) {
            mediaEngine.refreshSessions()
            return
        }

        // Cover ordinary application AND system notifications, including foreground and
        // persistent alerts and group summaries (some apps post only the summary). Media
        // and calls have already been routed to their dedicated engines above.
        val (progCur, progMax) = extractProgress(extras)
        val hasProgress = progMax > 0 && progCur in 0..progMax

        val settings = settingsRepository.settings.value.forIslandRendering()
        if (!settings.notificationsEnabled) return
        val nowElapsed = clock.elapsedRealtime()

        // Rate-limit high-frequency download/transfer progress notifications to <= 3 Hz (zero UI jank!)
        if (hasProgress) {
            val prevProgAt = lastProgressPostElapsed[sbn.key]
            if (prevProgAt != null && (nowElapsed - prevProgAt) in 0L..340L) return
            lastProgressPostElapsed[sbn.key] = nowElapsed
        }

        // Suppress self-reply echo reposts (WhatsApp, Telegram, Messages)
        if (isReplyEchoSuppressed(sbn.key, pkg, nowElapsed)) return

        val parsed = parseRichMessage(n, extras)
        // Some OEM/system notifications use ticker or inbox lines rather than standard text.
        if (parsed.title.isNullOrBlank() && parsed.body.isNullOrBlank() && n.tickerText.isNullOrBlank()) return

        // Suppress duplicate redraw bursts within 2.2s
        val fingerprint = "${parsed.title.orEmpty()}|${parsed.body.orEmpty()}"
        if (!hasProgress && isDuplicateBurst(sbn.key, fingerprint, nowElapsed)) return

        val appName = IntentLauncherHelper.resolveAppName(appContext, pkg)
        val appRule = settings.perAppRules[pkg]
        if (appRule?.behavior == PerAppBehavior.MUTED) return

        // Warm app icon cache asynchronously
        scope.launch(Dispatchers.Default) { artworkCache.getOrLoadAppIcon(appContext, pkg) }

        val locked = isDeviceLockedProvider()
        val isSecret = n.visibility == Notification.VISIBILITY_PRIVATE ||
            n.visibility == Notification.VISIBILITY_SECRET
        val shouldRedact = settings.privacyMode == PrivacyMode.ALWAYS_HIDE_CONTENT ||
            (appRule?.hideContent == true) ||
            (locked && (settings.privacyMode == PrivacyMode.LOCKSCREEN_ONLY || isSecret))

        // Cache sender/contact avatar bitmap (clamped to 128px)
        val avatarKey = if (!shouldRedact && parsed.avatar != null) {
            val key = "notif_av:${sbn.key.hashCode()}:${parsed.title.orEmpty().hashCode()}"
            scope.launch(Dispatchers.Default) {
                artworkCache.putDownsampledArtwork(key, parsed.avatar, maxEdgePx = 128)
            }
            key
        } else {
            null
        }

        // Inline RemoteInput quick reply extraction
        val reply = if (settings.inlineReplyEnabled && !shouldRedact) extractReplyHandle(n) else null

        // Bilingual OTP / verification code extraction (FA + EN)
        val otp = if (settings.otpQuickCopyEnabled && !shouldRedact) {
            OtpCodeExtractor.extract(title = parsed.title, body = parsed.body)
        } else {
            null
        }

        // Secondary native action chips (up to 2)
        val (actionItems, actionPis) = if (!shouldRedact) {
            extractActionChips(n, reply?.actionIntent)
        } else {
            emptyList<NotificationActionItem>() to emptyList()
        }

        val baseDurationMs = settings.notificationDurationSeconds.coerceIn(3, 12) * 1_000L
        val durationMs = when {
            otp != null -> (baseDurationMs + 2_500L).coerceAtMost(14_000L)
            reply != null -> (baseDurationMs + 600L).coerceAtMost(13_000L)
            appRule?.behavior == PerAppBehavior.PRIORITY_BOOST -> (baseDurationMs + 1_000L).coerceAtMost(13_000L)
            else -> baseDurationMs
        }
        val postWallMs = if (sbn.postTime > 0L) sbn.postTime else clock.currentTimeMillis()

        val notifActivity = IslandActivity.Notification(
            notificationKey = sbn.key,
            packageName = pkg,
            appName = appName,
            title = if (shouldRedact) null else parsed.title,
            body = if (shouldRedact) null else parsed.body,
            conversationTitle = if (shouldRedact) null else parsed.conversationTitle,
            avatarCacheKey = avatarKey,
            otpCode = otp,
            canInlineReply = reply != null,
            replyLabel = reply?.label,
            systemSmartReplies = reply?.suggestedChoices.orEmpty(),
            actions = actionItems,
            progressCurrent = if (hasProgress) progCur else -1,
            progressMax = if (hasProgress) progMax else 0,
            postTimeMs = postWallMs,
            alertUntilElapsedMs = nowElapsed + durationMs,
            alertDurationMs = durationMs,
            isContentRedacted = shouldRedact,
            forceCompactOnly = appRule?.behavior == PerAppBehavior.COMPACT_ONLY,
            priorityBoost = appRule?.behavior == PerAppBehavior.PRIORITY_BOOST || otp != null,
            canOpen = n.contentIntent != null
        )

        trimIntentCachesIfNeeded()
        n.contentIntent?.let { contentIntents[sbn.key] = it }
        if (reply != null) replyHandles[sbn.key] = reply else replyHandles.remove(sbn.key)
        if (actionPis.isNotEmpty()) actionIntents[sbn.key] = actionPis else actionIntents.remove(sbn.key)

        _activeNotifications.update { list ->
            (listOf(notifActivity) + list.filterNot { it.notificationKey == sbn.key }).take(MAX_ACTIVE_NOTIFS)
        }
        historyStore.updateOpenability(contentIntents.keys.toSet())

        if (!hasProgress) {
            scope.launch {
                if (!settings.focusActiveAt(clock.currentTimeMillis())) {
                    settingsRepository.incrementNotificationCount()
                    settingsRepository.incrementActivityCount()
                }
                val allowedByFilter = when (settings.filterMode) {
                    com.dynova.domain.model.NotificationFilterMode.ALL_EXCEPT_EXCLUDED ->
                        pkg !in settings.excludedPackages
                    com.dynova.domain.model.NotificationFilterMode.ALLOWED_ONLY ->
                        pkg in settings.allowedPackages
                }
                if (settings.notificationHistoryEnabled && allowedByFilter) {
                    runHistoryOperation { historyStore.record(
                        NotificationHistoryItem(
                            id = UUID.randomUUID().toString(),
                            notificationKey = sbn.key,
                            packageName = pkg,
                            appName = appName,
                            title = if (shouldRedact) null else parsed.title,
                            body = if (shouldRedact) null else parsed.body,
                            otpCode = if (shouldRedact) null else otp,
                            timestampMs = postWallMs,
                            wasRedacted = shouldRedact,
                            canOpen = n.contentIntent != null
                        )
                    ) }
                }
            }
        }
    }

    internal fun onRemoved(key: String) {
        contentIntents.remove(key)
        replyHandles.remove(key)
        actionIntents.remove(key)
        callHandles.remove(key)
        lastProgressPostElapsed.remove(key)
        _activeNotifications.update { list -> list.filterNot { it.notificationKey == key } }
        if (_notificationCall.value?.callKey == key) {
            _notificationCall.value = null
        }
        mediaEngine.onMediaNotificationRemoved(key)
        historyStore.updateOpenability(contentIntents.keys.toSet())
    }

    private fun ingestCall(sbn: StatusBarNotification, n: Notification, extras: Bundle) {
        val settings = settingsRepository.settings.value.forIslandRendering()
        if (!settings.callsEnabled) return
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        val appName = IntentLauncherHelper.resolveAppName(appContext, sbn.packageName)

        scope.launch(Dispatchers.Default) { artworkCache.getOrLoadAppIcon(appContext, sbn.packageName) }

        val callPerson = extractPersonExtra(extras, "android.callPerson")
        val callerName = callPerson?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: appName

        val callerBmp = extractPersonBitmap(callPerson) ?: extractLargeBitmap(n, extras)
        val avatarKey = if (callerBmp != null) {
            val k = "call_av:${sbn.key.hashCode()}"
            scope.launch(Dispatchers.Default) {
                artworkCache.putDownsampledArtwork(k, callerBmp, maxEdgePx = 144)
            }
            k
        } else {
            null
        }

        // Android 12+ CallStyle standard extras first (100% language-independent)
        val styleAnswer = extractPendingIntent(extras, "android.answerIntent")
        val styleDecline = extractPendingIntent(extras, "android.declineIntent")
        val styleHangUp = extractPendingIntent(extras, "android.hangUpIntent")
        val callType = extras.getInt("android.callType", -1) // 1=INCOMING, 2=ONGOING, 3=SCREENING

        // Universal EN/FA/AR dialer & VoIP action button fallback
        var fbAnswer: PendingIntent? = null
        var fbEnd: PendingIntent? = null
        for (act in n.actions.orEmpty()) {
            val pi = act.actionIntent ?: continue
            val lbl = act.title?.toString()?.lowercase().orEmpty()
            when {
                fbAnswer == null && CallActionLabels.isAnswer(lbl) -> fbAnswer = pi
                fbEnd == null && CallActionLabels.isEnd(lbl) -> fbEnd = pi
            }
        }

        val answerPi = styleAnswer ?: fbAnswer
        val usesChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val isIncoming = when (callType) {
            1, 3 -> true
            2 -> false
            else -> (answerPi != null || n.fullScreenIntent != null) && !usesChronometer
        }
        val endPi = if (isIncoming) {
            styleDecline ?: styleHangUp ?: fbEnd
        } else {
            styleHangUp ?: styleDecline ?: fbEnd
        }
        val openPi = n.contentIntent ?: n.fullScreenIntent

        val startElapsed: Long? = if (!isIncoming) {
            val w = n.`when`
            if (w > 1_000_000_000_000L && w <= nowWall + 5_000L) {
                (nowElapsed - (nowWall - w).coerceAtLeast(0L)).coerceAtLeast(0L)
            } else {
                val prev = _notificationCall.value
                if (prev?.callKey == sbn.key && prev.callStartElapsedMs != null) {
                    prev.callStartElapsedMs
                } else {
                    nowElapsed
                }
            }
        } else {
            null
        }

        val redacted = settings.privacyMode == PrivacyMode.ALWAYS_HIDE_CONTENT
        callHandles[sbn.key] = CallHandles(openPi, answerPi, endPi)
        openPi?.let { contentIntents[sbn.key] = it }

        _notificationCall.value = IslandActivity.Call(
            callKey = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            callerLabel = if (redacted) null else callerName,
            avatarCacheKey = if (redacted) null else avatarKey,
            callStatus = if (isIncoming) CallStatus.INCOMING else CallStatus.ACTIVE,
            callStartElapsedMs = startElapsed,
            isPrivateRedacted = redacted,
            canOpenCall = openPi != null,
            canAnswer = isIncoming && answerPi != null,
            canEnd = endPi != null
        )
    }

    override fun openNotification(notificationKey: String): Boolean {
        val pi = contentIntents[notificationKey] ?: return false
        val ok = IntentLauncherHelper.sendPendingIntentSafely(pi)
        if (ok) dismissNotification(notificationKey)
        return ok
    }

    override fun dismissNotification(notificationKey: String) {
        _activeNotifications.update { list -> list.filterNot { it.notificationKey == notificationKey } }
    }

    override fun sendInlineReply(notificationKey: String, replyText: String): Boolean {
        val text = replyText.trim()
        if (text.isEmpty()) return false
        val handle = replyHandles[notificationKey] ?: return false
        val now = clock.elapsedRealtime()
        val pkg = _activeNotifications.value.firstOrNull { it.notificationKey == notificationKey }?.packageName

        val fillIn = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        val bundle = Bundle()
        for (ri in handle.remoteInputs) {
            bundle.putCharSequence(ri.resultKey, text)
        }
        RemoteInput.addResultsToIntent(handle.remoteInputs, fillIn, bundle)

        suppressedReplyKeys[notificationKey] = now + REPLY_ECHO_KEY_MS
        if (!pkg.isNullOrBlank()) {
            suppressedReplyPackages[pkg] = now + REPLY_ECHO_PKG_MS
        }

        val ok = IntentLauncherHelper.sendPendingIntentWithFillIn(appContext, handle.actionIntent, fillIn)
        if (ok) {
            dismissNotification(notificationKey)
            diagnostics.log(
                subsystem = "Notifications.Reply",
                severity = DiagnosticSeverity.INFO,
                messageEn = "Sent inline quick reply",
                messageFa = "پاسخ سریع از داخل جزیره ارسال شد"
            )
        } else {
            suppressedReplyKeys.remove(notificationKey)
            if (pkg != null) suppressedReplyPackages.remove(pkg)
        }
        return ok
    }

    override fun triggerNotificationAction(notificationKey: String, actionIndex: Int): Boolean {
        val pi = actionIntents[notificationKey]?.getOrNull(actionIndex) ?: return false
        val ok = IntentLauncherHelper.sendPendingIntentSafely(pi)
        if (ok) dismissNotification(notificationKey)
        return ok
    }

    override fun copyOtpCode(notificationKey: String, otpCode: String): Boolean {
        val ok = IntentLauncherHelper.copySensitiveCodeToClipboard(appContext, "DYNOVA OTP", otpCode)
        if (ok) {
            diagnostics.log(
                subsystem = "Notifications.OTP",
                severity = DiagnosticSeverity.INFO,
                messageEn = "Verification code copied securely",
                messageFa = "کد تایید با محافظت امنیتی در حافظه کپی شد"
            )
        }
        return ok
    }

    override fun openActiveCall(): Boolean {
        val key = activeCall.value?.callKey ?: return false
        if (key == CellularCallMonitor.FALLBACK_KEY) return cellularMonitor.open()
        val pi = callHandles[key]?.openIntent
        if (pi != null) return IntentLauncherHelper.sendPendingIntentSafely(pi)
        val notified = _notificationCall.value
        val cell = cellularMonitor.call.value
        return if (notified?.callKey == key && cell != null && notified.packageName.isNotBlank() && notified.packageName == cell.packageName)
            cellularMonitor.open() else false
    }

    override fun answerActiveCall(): Boolean {
        val call = activeCall.value ?: return false
        if (call.callKey == CellularCallMonitor.FALLBACK_KEY) return cellularMonitor.answer()
        val pi = callHandles[call.callKey]?.answerIntent
        if (pi != null) return IntentLauncherHelper.sendPendingIntentSafely(pi)
        val cell = cellularMonitor.call.value
        return if (cell != null && call.packageName.isNotBlank() && call.packageName == cell.packageName)
            cellularMonitor.answer() else false
    }

    override fun endActiveCall(): Boolean {
        val call = activeCall.value ?: return false
        if (call.callKey == CellularCallMonitor.FALLBACK_KEY) return false
        val pi = callHandles[call.callKey]?.endOrDeclineIntent ?: return false
        // A successful PendingIntent send is not confirmation that the call ended.
        return IntentLauncherHelper.sendPendingIntentSafely(pi)
    }

    // Never include notification contents, OTPs or exception messages in diagnostics.
    private suspend fun runHistoryOperation(operation: suspend () -> Unit) {
        try {
            operation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            diagnostics.log(
                subsystem = "Notification history",
                severity = DiagnosticSeverity.ERROR,
                messageEn = "History could not be read or saved; existing data was retained where possible.",
                messageFa = "خواندن یا ذخیرهٔ تاریخچه ناموفق بود؛ داده‌های قبلی تا حد امکان حفظ شدند."
            )
        }
    }

    override suspend fun deleteHistoryItem(id: String) {
        runHistoryOperation { historyStore.deleteById(id) }
    }

    override suspend fun clearHistory() {
        runHistoryOperation { historyStore.clearAll() }
    }

    override fun refreshSystemCallAccess() { cellularMonitor.refresh() }

    override fun requestListenerRebind() {
        runCatching { NotificationListenerService.requestRebind(listenerComponent) }
    }

    private fun isReplyEchoSuppressed(key: String, pkg: String, nowElapsed: Long): Boolean {
        suppressedReplyKeys[key]?.let { until ->
            if (nowElapsed < until) return true
            suppressedReplyKeys.remove(key)
        }
        suppressedReplyPackages[pkg]?.let { until ->
            if (nowElapsed < until) return true
            suppressedReplyPackages.remove(pkg)
        }
        return false
    }

    private fun isDuplicateBurst(key: String, fingerprint: String, nowElapsed: Long): Boolean {
        if (recentFingerprints.size > MAX_CACHED_KEYS) {
            recentFingerprints.entries.removeIf { nowElapsed - it.value > 30_000L }
        }
        val prev = recentFingerprints.put("$key|$fingerprint", nowElapsed)
        return prev != null && (nowElapsed - prev) in 0L..DUPLICATE_WINDOW_MS
    }

    private fun trimIntentCachesIfNeeded() {
        if (contentIntents.size > MAX_CACHED_KEYS) {
            contentIntents.keys.take(contentIntents.size - MAX_CACHED_KEYS).forEach { k ->
                contentIntents.remove(k)
                replyHandles.remove(k)
                actionIntents.remove(k)
            }
        }
    }

    private data class RichMessage(
        val title: String?,
        val body: String?,
        val conversationTitle: String?,
        val avatar: Bitmap?
    )

    private fun firstNonBlank(vararg values: CharSequence?): String? =
        values.firstNotNullOfOrNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }

    private fun parseRichMessage(n: Notification, extras: Bundle): RichMessage {
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        val messages = getParcelableArray(extras, Notification.EXTRA_MESSAGES)
        if (!messages.isNullOrEmpty()) {
            val last = messages.lastOrNull() as? Bundle
            if (last != null) {
                val text = firstNonBlank(last.getCharSequence("text"), extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
                    extras.getCharSequence(Notification.EXTRA_TEXT), n.tickerText)
                val senderPerson = extractPersonExtra(last, "sender_person")
                val sender = senderPerson?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: last.getCharSequence("sender")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                val avatar = extractPersonBitmap(senderPerson) ?: extractLargeBitmap(n, extras)
                val title = sender
                    ?: convTitle
                    ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                if (!title.isNullOrBlank() || !text.isNullOrBlank()) {
                    return RichMessage(
                        title = title,
                        body = text,
                        conversationTitle = convTitle?.takeIf { it != title },
                        avatar = avatar
                    )
                }
            }
        }

        val title = firstNonBlank(extras.getCharSequence(Notification.EXTRA_TITLE),
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG), convTitle)
        val body = firstNonBlank(extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            extras.getCharSequence(Notification.EXTRA_TEXT), extras.getCharSequence(Notification.EXTRA_SUB_TEXT),
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull { !it.isNullOrBlank() }, n.tickerText)

        return RichMessage(
            title = title,
            body = body,
            conversationTitle = convTitle?.takeIf { it != title },
            avatar = extractLargeBitmap(n, extras)
        )
    }

    private fun extractReplyHandle(n: Notification): ReplyHandle? {
        for (act in n.actions.orEmpty()) {
            val pi = act.actionIntent ?: continue
            val inputs = act.remoteInputs ?: continue
            val freeForm = inputs.filter { it.allowFreeFormInput }
            if (freeForm.isNotEmpty()) {
                val primaryRi = freeForm.first()
                val lbl = primaryRi.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: act.title?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                val nativeChoices = primaryRi.choices.orEmpty()
                    .mapNotNull { ch -> ch?.toString()?.trim()?.takeIf { it.length in 1..28 } }
                    .distinct()
                    .take(4)
                return ReplyHandle(pi, inputs, lbl, nativeChoices)
            }
        }
        return null
    }

    private fun extractActionChips(
        n: Notification,
        replyIntent: PendingIntent?
    ): Pair<List<NotificationActionItem>, List<PendingIntent>> {
        val chips = ArrayList<NotificationActionItem>(2)
        val intents = ArrayList<PendingIntent>(2)
        for (act in n.actions.orEmpty()) {
            if (chips.size >= 2) break
            val pi = act.actionIntent ?: continue
            if (pi == replyIntent || !act.remoteInputs.isNullOrEmpty()) continue
            val title = act.title?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 24 }
                ?: continue
            chips.add(NotificationActionItem(index = chips.size, title = title))
            intents.add(pi)
        }
        return chips to intents
    }

    private fun extractProgress(extras: Bundle): Pair<Int, Int> {
        if (extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) return -1 to 0
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val cur = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        return cur to max
    }

    private fun isMediaStyle(n: Notification, extras: Bundle): Boolean {
        if (n.category == Notification.CATEGORY_TRANSPORT) return true
        return extras.getString(Notification.EXTRA_TEMPLATE).orEmpty().contains("MediaStyle", ignoreCase = true)
    }

    private fun isCallNotification(sbn: StatusBarNotification, n: Notification, extras: Bundle): Boolean {
        if (n.category == Notification.CATEGORY_CALL) return true
        if (extras.getString(Notification.EXTRA_TEMPLATE).orEmpty().contains("CallStyle", ignoreCase = true)) {
            return true
        }
        if (extras.containsKey("android.callType") || extras.containsKey("android.answerIntent")) return true
        return sbn.isOngoing &&
            sbn.packageName in KNOWN_DIALERS &&
            extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
    }

    private fun extractMediaToken(extras: Bundle): MediaSession.Token? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token
        }
    }.getOrNull()

    private fun extractPendingIntent(extras: Bundle, key: String): PendingIntent? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(key, PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable(key) as? PendingIntent
        }
    }.getOrNull()

    private fun extractPersonExtra(bundle: Bundle, key: String): Person? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            bundle.getParcelable(key, Person::class.java)
        } else {
            @Suppress("DEPRECATION")
            bundle.getParcelable(key) as? Person
        }
    }.getOrNull()

    private fun getParcelableArray(extras: Bundle, key: String): Array<out Parcelable>? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(key, Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(key)
        }
    }.getOrNull()

    private fun extractPersonBitmap(person: Person?): Bitmap? =
        person?.icon?.let { iconToBitmap(it) }

    private fun extractLargeBitmap(n: Notification, extras: Bundle): Bitmap? {
        n.getLargeIcon()?.let { icon ->
            iconToBitmap(icon)?.let { return it }
        }
        return runCatching {
            @Suppress("DEPRECATION")
            val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java)
            } else {
                extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap
            }
            bmp?.takeIf { !it.isRecycled }
        }.getOrNull()
    }

    private fun iconToBitmap(icon: Icon): Bitmap? = runCatching {
        val d = icon.loadDrawable(appContext) ?: return@runCatching null
        if (d is BitmapDrawable && d.bitmap != null && !d.bitmap.isRecycled) {
            return@runCatching d.bitmap
        }
        val w = d.intrinsicWidth.coerceIn(48, 256)
        val h = d.intrinsicHeight.coerceIn(48, 256)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        d.setBounds(0, 0, w, h)
        d.draw(canvas)
        out
    }.getOrNull()

    private companion object {
        const val MAX_ACTIVE_NOTIFS = 6
        const val MAX_CACHED_KEYS = 80
        const val DUPLICATE_WINDOW_MS = 2_200L
        const val REPLY_ECHO_KEY_MS = 9_500L
        const val REPLY_ECHO_PKG_MS = 2_600L

        val KNOWN_DIALERS = setOf(
            "com.google.android.dialer",
            "com.samsung.android.incallui",
            "com.android.incallui",
            "com.android.server.telecom",
            "com.miui.incallui"
        )
    }
}

/**
 * Manifest-registered Android NotificationListenerService forwarding system events safely to
 * [DynovaNotificationEngine]. Preserves exact component name across upgrades so permission stays granted.
 */
class DynovaNotificationListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        private var engineRef: DynovaNotificationEngine? = null

        @Volatile
        var isConnected: Boolean = false
            private set

        fun registerEngine(engine: DynovaNotificationEngine) {
            engineRef = engine
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        val initial = runCatching { activeNotifications }.getOrNull()
        engineRef?.onConnected(initial)
    }

    override fun onListenerDisconnected() {
        isConnected = false
        engineRef?.onDisconnected()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        engineRef?.onPosted(posted)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        engineRef?.onRemoved(key)
    }
}
