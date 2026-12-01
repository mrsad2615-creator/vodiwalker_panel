package com.dynova.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.util.AtomicFile
import com.dynova.core.HapticEngine
import com.dynova.core.IntentLauncherHelper
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.InstalledAppInfo
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.NotificationHistoryItem
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.model.TimerMode
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.DiagnosticsLogger
import com.dynova.domain.repository.InstalledAppsRepository
import com.dynova.domain.repository.QuickActionController
import com.dynova.domain.repository.SettingsRepository
import com.dynova.domain.repository.TimerEngineContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import com.dynova.domain.repository.HistoryStorageStatus

/**
 * Persistent bounded store for real notification history (stored locally in app-private storage).
 */
class NotificationHistoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val maxEntries: Int = 80
) {
    private val historyFile = File(context.applicationContext.filesDir, "notification_history_v2.json")
    private val atomicHistoryFile = AtomicFile(historyFile)
    private val mutex = Mutex()
    private var loaded = false // Access only while holding mutex.
    // Only failed writes are retained here, so a retry can actually replay the mutation.
    private var pendingWrite: List<NotificationHistoryItem>? = null

    private val _items = MutableStateFlow<List<NotificationHistoryItem>>(emptyList())
    val items: StateFlow<List<NotificationHistoryItem>> = _items.asStateFlow()
    private val _status = MutableStateFlow(HistoryStorageStatus.LOADING)
    val status: StateFlow<HistoryStorageStatus> = _status.asStateFlow()

    suspend fun retryLoad() { mutex.withLock {
        ensureLoaded()
        if (pendingWrite != null) flushPendingWrite()
        else if (_status.value == HistoryStorageStatus.ERROR)
            throw java.io.IOException("History operation remains unresolved; inspect storage or explicitly clear history")
    } }

    private suspend fun flushPendingWrite() {
        val pending = pendingWrite ?: return
        saveToDisk(pending)
        _items.value = pending
        pendingWrite = null
    }

    private suspend fun persistMutation(updated: List<NotificationHistoryItem>) {
        pendingWrite = updated
        flushPendingWrite()
    }

    init {
        scope.launch(Dispatchers.IO) {
            // Failure leaves the original file intact; mutations will retry rather than overwrite it.
            runCatching { mutex.withLock { ensureLoaded() } }
        }
    }

    suspend fun record(item: NotificationHistoryItem) {
        mutex.withLock {
            ensureLoaded()
            flushPendingWrite()
            val deduplicated = _items.value.filterNot { existing ->
                existing.packageName == item.packageName &&
                    existing.title == item.title &&
                    existing.body == item.body &&
                    kotlin.math.abs(existing.timestampMs - item.timestampMs) < 2_000L
            }
            val updated = (listOf(item) + deduplicated).take(maxEntries)
            persistMutation(updated)
        }
    }

    suspend fun deleteById(id: String) {
        mutex.withLock {
            ensureLoaded()
            flushPendingWrite()
            val updated = _items.value.filterNot { it.id == id }
            persistMutation(updated)
        }
    }

    suspend fun clearAll() {
        mutex.withLock {
            try {
                withContext(Dispatchers.IO) {
                    atomicHistoryFile.delete()
                    if (historyFile.exists() || File(historyFile.path + ".bak").exists() || File(historyFile.path + ".new").exists())
                        throw java.io.IOException("Unable to clear history")
                }
                loaded = true
                pendingWrite = null
                _items.value = emptyList()
                _status.value = HistoryStorageStatus.READY
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { _status.value = HistoryStorageStatus.ERROR; throw e }
        }
    }

    fun updateOpenability(activeKeys: Set<String>) {
        _items.update { list ->
            list.map { it.copy(canOpen = it.notificationKey in activeKeys) }
        }
    }

    // Caller holds mutex; initialization must precede any read-modify-write.
    private suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        if (loaded) return@withContext
        try {
        if (historyFile.exists() || File(historyFile.path + ".bak").exists()) {
            val raw = atomicHistoryFile.readFully().toString(Charsets.UTF_8)
            val array = JSONArray(raw)
            val result = buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        NotificationHistoryItem(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            notificationKey = obj.optString("key", ""),
                            packageName = obj.optString("pkg", ""),
                            appName = obj.optString("app", ""),
                            title = obj.optString("title", "").takeIf { it.isNotBlank() },
                            body = obj.optString("body", "").takeIf { it.isNotBlank() },
                            otpCode = obj.optString("otp", "").takeIf { it.isNotBlank() },
                            timestampMs = obj.optLong("ts", 0L),
                            wasRedacted = obj.optBoolean("redacted", false),
                            canOpen = false
                        )
                    )
                }
            }
            _items.value = result.take(maxEntries)
        }
        loaded = true
        _status.value = HistoryStorageStatus.READY
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (e: Exception) { _status.value = HistoryStorageStatus.ERROR; throw e }
    }

    private suspend fun saveToDisk(items: List<NotificationHistoryItem>) = withContext(Dispatchers.IO) {
            val array = JSONArray()
            items.forEach { item ->
                array.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("key", item.notificationKey)
                        put("pkg", item.packageName)
                        put("app", item.appName)
                        put("title", item.title.orEmpty())
                        put("body", item.body.orEmpty())
                        put("otp", item.otpCode.orEmpty())
                        put("ts", item.timestampMs)
                        put("redacted", item.wasRedacted)
                    }
                )
            }
            val stream = try { atomicHistoryFile.startWrite() } catch (e: Exception) {
                _status.value = HistoryStorageStatus.ERROR
                throw e
            }
            try {
                stream.write(array.toString().toByteArray(Charsets.UTF_8))
                atomicHistoryFile.finishWrite(stream)
                _status.value = HistoryStorageStatus.READY
            } catch (e: Exception) {
                atomicHistoryFile.failWrite(stream)
                _status.value = HistoryStorageStatus.ERROR
                throw e
            }
    }
}

/**
 * Discovers real launchable and media-capable applications on the device for per-app rules,
 * exclusion lists, and preferred player selection.
 */
class InstalledAppsRepositoryImpl(context: Context) : InstalledAppsRepository {

    private val appContext = context.applicationContext
    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    override val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val knownMediaPackages = setOf(
        "com.spotify.music",
        "com.spotify.lite",
        "com.google.android.apps.youtube.music",
        "com.google.android.youtube",
        "com.apple.android.music",
        "com.soundcloud.android",
        "deezer.android.app",
        "com.aspiro.tidal",
        "org.videolan.vlc",
        "com.maxmpz.audioplayer",
        "com.sec.android.app.music",
        "com.miui.player",
        "in.krosbits.musicolet",
        "code.name.monkey.retromusic"
    )

    override suspend fun loadIfNeeded(forceRefresh: Boolean) {
        if (!forceRefresh && _installedApps.value.isNotEmpty()) return
        val apps = withContext(Dispatchers.IO) {
            runCatching { queryLaunchableApps() }.getOrDefault(emptyList())
        }
        _installedApps.value = apps
    }

    private fun queryLaunchableApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val selfPkg = appContext.packageName

        val mediaServicePackages = runCatching {
            val mediaBrowserIntent = Intent("android.media.browse.MediaBrowserService")
            val media3Intent = Intent("androidx.media3.session.MediaSessionService")
            val s1 = queryServicePackages(pm, mediaBrowserIntent)
            val s2 = queryServicePackages(pm, media3Intent)
            s1 + s2 + knownMediaPackages
        }.getOrDefault(knownMediaPackages)

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        return resolved
            .asSequence()
            .mapNotNull { ri -> ri.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != selfPkg }
            .map { appInfo ->
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrDefault(appInfo.packageName)
                val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                val isMedia = appInfo.packageName in mediaServicePackages ||
                    (appInfo.category == ApplicationInfo.CATEGORY_AUDIO)
                InstalledAppInfo(
                    packageName = appInfo.packageName,
                    appName = label,
                    isMediaCapable = isMedia,
                    isSystemApp = isSys
                )
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.appName })
            .toList()
    }

    private fun queryServicePackages(pm: PackageManager, intent: Intent): Set<String> {
        val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, 0)
        }
        return list.mapNotNull { it.serviceInfo?.packageName }.toSet()
    }
}

/**
 * Real precision Countdown Timer & Stopwatch engine powered by ClockProvider.elapsedRealtime().
 * Avoids wasteful per-millisecond wakeups: UI interpolates smoothly while visible, and this engine
 * only wakes at key state transitions (entering finishing-soon window and exact completion).
 */
class TimerEngineImpl(
    private val scope: CoroutineScope,
    private val clock: ClockProvider,
    private val settingsRepository: SettingsRepository?,
    private val hapticEngine: HapticEngine?,
    private val diagnostics: DiagnosticsLogger?,
    private val checkpointStore: TimerCheckpointStore? = null,
    private val bootCountProvider: () -> Int = { -1 }
) : TimerEngineContract {

    companion object {
        const val FINISHING_SOON_THRESHOLD_MS = 15_000L
    }

    private val _activeTimer = MutableStateFlow<IslandActivity.Timer?>(null)
    override val activeTimer: StateFlow<IslandActivity.Timer?> = _activeTimer.asStateFlow()

    private val _timerCompletedToken = MutableStateFlow(0L)
    override val timerCompletedToken: StateFlow<Long> = _timerCompletedToken.asStateFlow()

    private var transitionJob: Job? = null
    private val userRevision = AtomicLong(0L)

    init {
        checkpointStore?.let { store ->
            scope.launch {
                val checkpoint = try { store.read() } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    diagnostics?.log("Timer", DiagnosticSeverity.ERROR,
                        "Timer checkpoint could not be read; the existing file was preserved.",
                        "خواندن ذخیرهٔ تایمر ناموفق بود؛ فایل قبلی حفظ شد.")
                    return@launch
                }
                if (checkpoint != null && userRevision.get() == 0L) {
                    val now = clock.elapsedRealtime()
                    val boot = bootCountProvider()
                    val recovered = recoverTimerCheckpoint(checkpoint, boot, now)
                    _activeTimer.value = recovered
                    if (checkpoint.timer.isRunning && !recovered.isRunning && !recovered.isFinished) {
                        diagnostics?.log("Timer", DiagnosticSeverity.WARNING,
                            "Timer restored paused because the device boot changed or could not be verified.",
                            "تایمر به‌دلیل تغییر یا نامشخص بودن راه‌اندازی دستگاه به‌صورت متوقف بازیابی شد.")
                    }
                    if (recovered.mode == TimerMode.COUNTDOWN && recovered.isRunning) scheduleCountdownTransitions(recovered)
                }
                // StateFlow emits the latest state after loading, including any user action
                // that arrived during disk I/O. Commits are serialized by this collector.
                _activeTimer.collect { timer ->
                    try {
                        store.write(timer?.let { TimerCheckpoint(it, bootCountProvider(), clock.elapsedRealtime()) })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        diagnostics?.log("Timer", DiagnosticSeverity.ERROR,
                            "Timer state could not be saved; recovery is not guaranteed.",
                            "ذخیرهٔ تایمر ناموفق بود؛ بازیابی تضمین نمی‌شود.")
                    }
                }
            }
        }
    }

    override fun startCountdown(durationMs: Long, label: String?) {
        userRevision.incrementAndGet()
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        val now = clock.elapsedRealtime()
        val target = now + safeDuration
        val timer = IslandActivity.Timer(
            timerId = "cd_$now",
            mode = TimerMode.COUNTDOWN,
            label = label?.takeIf { it.isNotBlank() },
            totalDurationMs = safeDuration,
            targetElapsedMs = target,
            startElapsedMs = now,
            accumulatedMs = safeDuration,
            isRunning = true,
            isFinished = false,
            isFinishingSoon = safeDuration <= FINISHING_SOON_THRESHOLD_MS
        )
        _activeTimer.value = timer
        scope.launch { settingsRepository?.incrementActivityCount() }
        diagnostics?.log(
            subsystem = "Timer",
            severity = DiagnosticSeverity.INFO,
            messageEn = "Countdown started (${safeDuration / 1000}s)",
            messageFa = "شمارش معکوس آغاز شد (${safeDuration / 1000} ثانیه)"
        )
        scheduleCountdownTransitions(timer)
    }

    override fun startStopwatch(label: String?) {
        userRevision.incrementAndGet()
        transitionJob?.cancel()
        val now = clock.elapsedRealtime()
        _activeTimer.value = IslandActivity.Timer(
            timerId = "sw_$now",
            mode = TimerMode.STOPWATCH,
            label = label?.takeIf { it.isNotBlank() },
            totalDurationMs = 0L,
            targetElapsedMs = 0L,
            startElapsedMs = now,
            accumulatedMs = 0L,
            isRunning = true,
            isFinished = false,
            isFinishingSoon = false
        )
        scope.launch { settingsRepository?.incrementActivityCount() }
        diagnostics?.log(
            subsystem = "Timer",
            severity = DiagnosticSeverity.INFO,
            messageEn = "Stopwatch started",
            messageFa = "کرنومتر آغاز شد"
        )
    }

    override fun pauseOrResume() {
        val current = _activeTimer.value ?: return
        userRevision.incrementAndGet()
        if (current.isFinished) {
            stopAndClear()
            return
        }
        val now = clock.elapsedRealtime()
        when (current.mode) {
            TimerMode.COUNTDOWN -> {
                if (current.isRunning) {
                    transitionJob?.cancel()
                    val remaining = (current.targetElapsedMs - now).coerceAtLeast(0L)
                    _activeTimer.value = current.copy(
                        isRunning = false,
                        accumulatedMs = remaining,
                        targetElapsedMs = now + remaining,
                        isFinishingSoon = remaining in 1L..FINISHING_SOON_THRESHOLD_MS
                    )
                } else {
                    val remaining = current.accumulatedMs.coerceAtLeast(1_000L)
                    val resumed = current.copy(
                        isRunning = true,
                        startElapsedMs = now,
                        targetElapsedMs = now + remaining,
                        isFinishingSoon = remaining <= FINISHING_SOON_THRESHOLD_MS
                    )
                    _activeTimer.value = resumed
                    scheduleCountdownTransitions(resumed)
                }
            }
            TimerMode.STOPWATCH -> {
                if (current.isRunning) {
                    val total = current.accumulatedMs + (now - current.startElapsedMs).coerceAtLeast(0L)
                    _activeTimer.value = current.copy(
                        isRunning = false,
                        accumulatedMs = total
                    )
                } else {
                    _activeTimer.value = current.copy(
                        isRunning = true,
                        startElapsedMs = now
                    )
                }
            }
        }
    }

    override fun addOneMinute() {
        val current = _activeTimer.value ?: return
        userRevision.incrementAndGet()
        if (current.mode != TimerMode.COUNTDOWN) return
        val now = clock.elapsedRealtime()
        val extra = 60_000L
        val updated = if (current.isFinished) {
            current.copy(
                totalDurationMs = current.totalDurationMs + extra,
                targetElapsedMs = now + extra,
                startElapsedMs = now,
                accumulatedMs = extra,
                isRunning = true,
                isFinished = false,
                isFinishingSoon = false
            )
        } else if (current.isRunning) {
            val newTarget = current.targetElapsedMs + extra
            val remaining = (newTarget - now).coerceAtLeast(0L)
            current.copy(
                totalDurationMs = current.totalDurationMs + extra,
                targetElapsedMs = newTarget,
                accumulatedMs = remaining,
                isFinishingSoon = remaining <= FINISHING_SOON_THRESHOLD_MS
            )
        } else {
            val newRem = current.accumulatedMs + extra
            current.copy(
                totalDurationMs = current.totalDurationMs + extra,
                accumulatedMs = newRem,
                targetElapsedMs = now + newRem,
                isFinishingSoon = newRem <= FINISHING_SOON_THRESHOLD_MS
            )
        }
        _activeTimer.value = updated
        if (updated.isRunning) scheduleCountdownTransitions(updated)
    }

    override fun reset() {
        val current = _activeTimer.value ?: return
        userRevision.incrementAndGet()
        transitionJob?.cancel()
        val now = clock.elapsedRealtime()
        _activeTimer.value = when (current.mode) {
            TimerMode.COUNTDOWN -> current.copy(
                targetElapsedMs = now + current.totalDurationMs,
                startElapsedMs = now,
                accumulatedMs = current.totalDurationMs,
                isRunning = false,
                isFinished = false,
                isFinishingSoon = false
            )
            TimerMode.STOPWATCH -> current.copy(
                startElapsedMs = now,
                accumulatedMs = 0L,
                isRunning = false,
                isFinished = false,
                isFinishingSoon = false
            )
        }
    }

    override fun stopAndClear() {
        userRevision.incrementAndGet()
        transitionJob?.cancel()
        _activeTimer.value = null
    }

    fun computeDisplayMillis(timer: IslandActivity.Timer, nowElapsedMs: Long): Long {
        return when (timer.mode) {
            TimerMode.COUNTDOWN -> {
                when {
                    timer.isFinished -> 0L
                    timer.isRunning -> (timer.targetElapsedMs - nowElapsedMs).coerceIn(0L, timer.totalDurationMs)
                    else -> timer.accumulatedMs.coerceIn(0L, timer.totalDurationMs)
                }
            }
            TimerMode.STOPWATCH -> {
                if (timer.isRunning) {
                    (timer.accumulatedMs + (nowElapsedMs - timer.startElapsedMs).coerceAtLeast(0L))
                        .coerceAtLeast(0L)
                } else {
                    timer.accumulatedMs.coerceAtLeast(0L)
                }
            }
        }
    }

    private fun scheduleCountdownTransitions(timer: IslandActivity.Timer) {
        transitionJob?.cancel()
        transitionJob = scope.launch {
            while (isActive) {
                val snap = _activeTimer.value ?: return@launch
                if (snap.timerId != timer.timerId || !snap.isRunning || snap.isFinished) return@launch
                val now = clock.elapsedRealtime()
                val remaining = snap.targetElapsedMs - now
                if (remaining <= 0L) {
                    _activeTimer.value = snap.copy(
                        isRunning = false,
                        isFinished = true,
                        isFinishingSoon = true,
                        accumulatedMs = 0L
                    )
                    _timerCompletedToken.value = now
                    hapticEngine?.timerFinished()
                    settingsRepository?.incrementTimerCompletedCount()
                    diagnostics?.log(
                        subsystem = "Timer",
                        severity = DiagnosticSeverity.INFO,
                        messageEn = "Countdown completed",
                        messageFa = "زمان تایمر به پایان رسید"
                    )
                    return@launch
                }
                if (!snap.isFinishingSoon && remaining <= FINISHING_SOON_THRESHOLD_MS) {
                    _activeTimer.value = snap.copy(isFinishingSoon = true)
                }
                val nextWake = if (remaining > FINISHING_SOON_THRESHOLD_MS) {
                    (remaining - FINISHING_SOON_THRESHOLD_MS).coerceAtMost(5_000L)
                } else {
                    remaining.coerceAtMost(250L)
                }
                delay(nextWake.coerceAtLeast(50L))
            }
        }
    }
}

/**
 * Real system Quick Action controller (Flashlight via CameraManager, Timer, Focus Mode,
 * Preferred Media Player launcher, AudioManager ringer status, Island temporary hide).
 */
class QuickActionControllerImpl(
    context: Context,
    scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val timerEngine: TimerEngineContract,
    private val openPlayerCallback: () -> Boolean,
    private val diagnostics: DiagnosticsLogger
) : QuickActionController {

    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var torchCameraId: String? = null
    private val _state = MutableStateFlow(QuickActionState())
    override val state: StateFlow<QuickActionState> = _state.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                _state.update { it.copy(flashlightAvailable = true, flashlightOn = enabled) }
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchCameraId) {
                _state.update { it.copy(flashlightOn = false) }
            }
        }
    }

    init {
        resolveTorchCamera()
        runCatching {
            if (torchCameraId != null) {
                cameraManager?.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
            }
        }
        scope.launch {
            settingsRepository.settings.collect { s ->
                _state.update { it.copy(focusModeOn = s.focusModeEnabled) }
            }
        }
        scope.launch {
            timerEngine.activeTimer.collect { t ->
                _state.update { it.copy(timerActive = t != null) }
            }
        }
        scope.launch {
            com.dynova.core.DynovaSystemActionBridge.isAvailable.collect { avail ->
                _state.update { it.copy(superActionsAvailable = avail) }
            }
        }
        refresh()
    }

    private fun resolveTorchCamera() {
        torchCameraId = runCatching {
            val cm = cameraManager ?: return@runCatching null
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
        _state.update { it.copy(flashlightAvailable = torchCameraId != null) }
    }

    override fun refresh() {
        val rawMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        val (en, fa) = when (rawMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent" to "بی‌صدا"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate" to "لرزش"
            else -> "Ring" to "صدادار"
        }
        _state.update {
            it.copy(
                flashlightAvailable = torchCameraId != null,
                ringerModeLabelEn = en,
                ringerModeLabelFa = fa,
                ringerMode = rawMode,
                focusModeOn = settingsRepository.settings.value.focusModeEnabled,
                timerActive = timerEngine.activeTimer.value != null,
                superActionsAvailable = com.dynova.core.DynovaSystemActionBridge.isAvailable.value
            )
        }
    }

    override suspend fun execute(action: QuickActionType) {
        when (action) {
            QuickActionType.FLASHLIGHT -> {
                val id = torchCameraId ?: return
                val next = !_state.value.flashlightOn
                runCatching {
                    cameraManager?.setTorchMode(id, next)
                    _state.update { it.copy(flashlightOn = next) }
                }.onFailure { err ->
                    diagnostics.log(
                        subsystem = "QuickAction",
                        severity = DiagnosticSeverity.WARNING,
                        messageEn = "Torch unavailable: ${err.message ?: "camera busy"}",
                        messageFa = "چراغ‌قوه در دسترس نیست (دوربین مشغول یا ناموجود)"
                    )
                }
            }
            QuickActionType.TIMER_5_MIN -> {
                if (timerEngine.activeTimer.value != null) {
                    timerEngine.pauseOrResume()
                } else {
                    timerEngine.startCountdown(5 * 60_000L, null)
                }
            }
            QuickActionType.FOCUS_MODE -> {
                settingsRepository.update { it.copy(focusModeEnabled = !it.focusModeEnabled) }
            }
            QuickActionType.OPEN_PLAYER -> {
                val opened = openPlayerCallback()
                if (!opened) {
                    val pref = settingsRepository.settings.value.preferredPlayerPackage
                    if (pref.isNotBlank()) {
                        IntentLauncherHelper.launchPackage(appContext, pref)
                    }
                }
            }
            QuickActionType.RINGER_STATUS -> {
                val am = audioManager
                val switched = runCatching {
                    if (am != null) {
                        val next = if (am.ringerMode == AudioManager.RINGER_MODE_VIBRATE) {
                            AudioManager.RINGER_MODE_NORMAL
                        } else {
                            AudioManager.RINGER_MODE_VIBRATE
                        }
                        am.ringerMode = next
                        true
                    } else false
                }.getOrDefault(false)
                if (!switched) {
                    runCatching { am?.adjustVolume(AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) }
                }
                refresh()
            }
            QuickActionType.AUDIO_OUTPUT -> {
                IntentLauncherHelper.openAudioOutputSwitcher(appContext)
            }
            QuickActionType.LOCK_SCREEN -> {
                com.dynova.core.DynovaSystemActionBridge.perform(
                    com.dynova.core.DynovaSystemActionBridge.SystemAction.LOCK_SCREEN
                )
            }
            QuickActionType.SCREENSHOT -> {
                com.dynova.core.DynovaSystemActionBridge.perform(
                    com.dynova.core.DynovaSystemActionBridge.SystemAction.TAKE_SCREENSHOT
                )
            }
            QuickActionType.HIDE_ISLAND -> {
                settingsRepository.update { it.copy(temporarilyHidden = true) }
            }
        }
    }
}
