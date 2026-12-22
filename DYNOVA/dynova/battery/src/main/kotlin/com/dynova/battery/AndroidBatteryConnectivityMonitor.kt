package com.dynova.battery

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.dynova.domain.model.forIslandRendering
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.PlugType
import com.dynova.domain.repository.BatteryConnectivityContract
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.DiagnosticsLogger
import com.dynova.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * DYNOVA v4.0 Event-Driven Battery, Real Charging Wattage, Bluetooth Headset + Battery %,
 * Wired Audio, iOS-Style Ringer Mode (Silent / Vibrate / Ring), Keyguard Lock, and Power-Save Monitor.
 *
 * Pure OS callback & broadcast architecture — zero background polling loops, zero wakelocks.
 */
class AndroidBatteryConnectivityMonitor(
    context: Context,
    @Suppress("UnusedPrivateProperty")
    private val scope: CoroutineScope,
    private val clock: ClockProvider,
    private val settingsRepository: SettingsRepository,
    private val diagnostics: DiagnosticsLogger,
    private val onHeadphoneRouteChanged: () -> Unit = {},
    private val onMediaVolumeChanged: (Int) -> Unit = {}
) : BatteryConnectivityContract {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val keyguardManager = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    private val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val registered = AtomicBoolean(false)

    private val _batteryState = MutableStateFlow<IslandActivity.Battery?>(null)
    override val batteryState: StateFlow<IslandActivity.Battery?> = _batteryState.asStateFlow()

    private val _connectivityEvent = MutableStateFlow<IslandActivity.Connectivity?>(null)
    override val connectivityEvent: StateFlow<IslandActivity.Connectivity?> = _connectivityEvent.asStateFlow()

    private val _isScreenInteractive = MutableStateFlow(powerManager?.isInteractive ?: true)
    override val isScreenInteractive: StateFlow<Boolean> = _isScreenInteractive.asStateFlow()

    private val _isSystemBatterySaver = MutableStateFlow(powerManager?.isPowerSaveMode ?: false)
    override val isSystemBatterySaver: StateFlow<Boolean> = _isSystemBatterySaver.asStateFlow()

    private val _isRegistered = MutableStateFlow(false)
    override val isRegistered: StateFlow<Boolean> = _isRegistered.asStateFlow()

    private val _isDeviceLocked = MutableStateFlow(queryDeviceLocked())
    override val isDeviceLocked: StateFlow<Boolean> = _isDeviceLocked.asStateFlow()

    private val btBatteryLevels = ConcurrentHashMap<String, Int>()

    private var initializedBattery = false
    private var lastCharging = false
    private var warnedLow20 = false
    private var warnedCritical10 = false
    private var alertedFull = false
    private var audioBaselineReady = false
    private var lastRingerMode: Int = -1
    private var lastRingerAlertElapsedMs: Long = 0L
    private var lastMediaVolumeIndex: Int = -1
    private var lastDndFilter: Int = -1
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (!audioBaselineReady) {
                audioBaselineReady = true
                return
            }
            val wired = addedDevices.firstOrNull { isWiredHeadset(it.type) }
            if (wired != null) {
                onHeadphoneRouteChanged()
                emitConnectivity(
                    kind = ConnectivityEventKind.HEADPHONES_CONNECTED,
                    deviceName = wired.productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL },
                    batteryPercent = null,
                    durationMs = 3_600L
                )
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val wired = removedDevices.firstOrNull { isWiredHeadset(it.type) }
            if (wired != null) {
                onHeadphoneRouteChanged()
                emitConnectivity(
                    kind = ConnectivityEventKind.HEADPHONES_DISCONNECTED,
                    deviceName = null,
                    batteryPercent = null,
                    durationMs = 3_000L
                )
            }
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryIntent(intent)
                Intent.ACTION_SCREEN_ON -> {
                    _isScreenInteractive.value = true
                    _isDeviceLocked.value = queryDeviceLocked()
                    diagnostics.updateHealth { it.copy(screenInteractive = true) }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    _isScreenInteractive.value = false
                    _isDeviceLocked.value = true
                    diagnostics.updateHealth { it.copy(screenInteractive = false) }
                }
                Intent.ACTION_USER_PRESENT -> {
                    _isDeviceLocked.value = false
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    val on = powerManager?.isPowerSaveMode ?: false
                    _isSystemBatterySaver.value = on
                    diagnostics.updateHealth { it.copy(systemBatterySaverOn = on) }
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> handleRingerModeChanged(intent)
                ACTION_VOLUME_CHANGED -> handleVolumeChanged(intent)
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> handleDndChanged()
                ACTION_BT_BATTERY_LEVEL_CHANGED -> handleBtBatteryChanged(intent)
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> handleBluetoothIntent(intent)
            }
        }
    }

    override fun hasDndPolicyAccess(): Boolean =
        runCatching { notificationManager?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)

    /**
     * Apply DYNOVA Focus without taking ownership of a DND mode the user enabled elsewhere.
     * When enabling from ALL, remember that previous filter and restore it on End focus. If the
     * current filter is already non-ALL and was not enabled by DYNOVA, refuse to change it.
     */
    override fun setDndEnabled(enabled: Boolean): Boolean {
        val manager = notificationManager ?: return false
        if (!hasDndPolicyAccess()) return false
        val prefs = appContext.getSharedPreferences("dynova_dnd_policy", Context.MODE_PRIVATE)
        return runCatching {
            val current = manager.currentInterruptionFilter
            val ownsFilter = prefs.getBoolean("owns_filter", false)
            if (enabled) {
                if (ownsFilter) return@runCatching current != NotificationManager.INTERRUPTION_FILTER_ALL
                if (current != NotificationManager.INTERRUPTION_FILTER_ALL) return@runCatching false
                prefs.edit().putInt("previous_filter", current).apply()
                manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                // The platform broadcasts the confirmed filter state asynchronously; a non-throwing
                // set request is accepted here, while the next system event remains authoritative.
                prefs.edit().putBoolean("owns_filter", true).apply()
                true
            } else {
                if (!ownsFilter) return@runCatching current == NotificationManager.INTERRUPTION_FILTER_ALL
                // Respect a manual system change made after DYNOVA enabled Focus; do not undo it.
                if (current != NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                    prefs.edit().remove("owns_filter").remove("previous_filter").apply()
                    return@runCatching false
                }
                val previous = prefs.getInt("previous_filter", NotificationManager.INTERRUPTION_FILTER_ALL)
                    .takeIf { it > 0 } ?: NotificationManager.INTERRUPTION_FILTER_ALL
                manager.setInterruptionFilter(previous)
                prefs.edit().remove("owns_filter").remove("previous_filter").apply()
                true
            }
        }.getOrDefault(false)
    }

    override fun openDndPolicySettings(): Boolean = runCatching {
        appContext.startActivity(
            Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

    fun start() {
        if (!registered.compareAndSet(false, true)) return
        _isScreenInteractive.value = powerManager?.isInteractive ?: true
        _isSystemBatterySaver.value = powerManager?.isPowerSaveMode ?: false
        _isDeviceLocked.value = queryDeviceLocked()
        lastRingerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        lastMediaVolumeIndex = runCatching {
            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
        }.getOrDefault(-1)
        lastDndFilter = runCatching {
            notificationManager?.currentInterruptionFilter ?: -1
        }.getOrDefault(-1)
        audioBaselineReady = false

        runCatching {
            audioManager?.registerAudioDeviceCallback(
                audioDeviceCallback,
                Handler(Looper.getMainLooper())
            )
            // If no devices exist, registerAudioDeviceCallback won't fire initial callback — arm after post
            Handler(Looper.getMainLooper()).post { audioBaselineReady = true }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(ACTION_VOLUME_CHANGED)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(ACTION_BT_BATTERY_LEVEL_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            _isRegistered.value = true
            diagnostics.updateHealth {
                it.copy(
                    batteryReceiverRegistered = true,
                    screenInteractive = _isScreenInteractive.value,
                    systemBatterySaverOn = _isSystemBatterySaver.value
                )
            }
            diagnostics.log(
                subsystem = "SystemMonitor",
                severity = DiagnosticSeverity.INFO,
                messageEn = "Battery wattage, BT battery %, and Ringer monitor online",
                messageFa = "پایشگر توان شارژ، باتری هندزفری و حالت صدا فعال شد"
            )
        }
    }

    fun stop() {
        if (!registered.compareAndSet(true, false)) return
        _isRegistered.value = false
        runCatching { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching { appContext.unregisterReceiver(receiver) }
        diagnostics.updateHealth { it.copy(batteryReceiverRegistered = false) }
    }

    override fun dismissConnectivityAlert() {
        _connectivityEvent.value = null
    }

    override fun dismissBatteryPulse() {
        val cur = _batteryState.value ?: return
        _batteryState.value = cur.copy(alertUntilElapsedMs = 0L)
    }

    private fun queryDeviceLocked(): Boolean =
        runCatching { keyguardManager?.isDeviceLocked == true || keyguardManager?.isKeyguardLocked == true }
            .getOrDefault(false)

    private fun handleBatteryIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return
        val percent = ((level * 100f) / scale).toInt().coerceIn(0, 100)

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val pluggedRaw = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val plugType = when (pluggedRaw) {
            BatteryManager.BATTERY_PLUGGED_AC -> PlugType.AC
            BatteryManager.BATTERY_PLUGGED_USB -> PlugType.USB
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> PlugType.WIRELESS
            BatteryManager.BATTERY_PLUGGED_DOCK -> PlugType.DOCK
            else -> PlugType.NONE
        }
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL || (percent >= 100 && plugType != PlugType.NONE)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || isFull || plugType != PlugType.NONE
        val isLow = !isCharging && percent <= 20
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            .takeIf { it in -200..900 }
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
            .takeIf { it in 2_000..25_000 }
        val watts = if (isCharging) estimateChargingWatts(intent, voltageMv) else null

        val now = clock.elapsedRealtime()
        var alertUntil = _batteryState.value?.alertUntilElapsedMs?.takeIf { it > now } ?: 0L

        if (!initializedBattery) {
            initializedBattery = true
            lastCharging = isCharging
            warnedLow20 = percent <= 20
            warnedCritical10 = percent <= 10
            alertedFull = isFull
        } else {
            if (percent > 24) warnedLow20 = false
            if (percent > 14) warnedCritical10 = false
            if (percent < 97 || !isCharging) alertedFull = false

            val alertsAllowed = settingsRepository.settings.value.forIslandRendering().batteryAlertsEnabled
            if (alertsAllowed) {
                when {
                    isCharging && !lastCharging -> alertUntil = now + 4_800L
                    !isCharging && lastCharging -> {
                        // Keep the battery activity in its original slot. Publishing unplug as
                        // connectivity overwrote a concurrent volume HUD in the shared StateFlow.
                        alertUntil = now + 2_800L
                    }
                    isFull && !alertedFull -> {
                        alertedFull = true
                        alertUntil = now + 5_000L
                    }
                    !isCharging && percent <= 10 && !warnedCritical10 -> {
                        warnedCritical10 = true
                        warnedLow20 = true
                        alertUntil = now + 6_200L
                    }
                    !isCharging && percent <= 20 && !warnedLow20 -> {
                        warnedLow20 = true
                        alertUntil = now + 5_200L
                    }
                }
            }
            lastCharging = isCharging
        }

        _batteryState.value = IslandActivity.Battery(
            percentage = percent,
            isCharging = isCharging,
            isFull = isFull,
            plugType = plugType,
            temperatureTenthsC = tempTenths,
            voltageMv = voltageMv,
            chargingWatts = watts,
            isLowBattery = isLow,
            alertUntilElapsedMs = alertUntil
        )
    }

    private fun estimateChargingWatts(intent: Intent, voltageMv: Int?): Float? {
        // First check negotiated charger power extras exposed by AOSP / Samsung / Pixel / Xiaomi
        val maxCurrentUa = intent.getIntExtra("max_charging_current", 0)
        val maxVoltageUv = intent.getIntExtra("max_charging_voltage", 0)
        if (maxCurrentUa > 0 && maxVoltageUv > 0) {
            val w = (maxCurrentUa / 1_000_000f) * (maxVoltageUv / 1_000_000f)
            if (w in 3f..160f) return w
        }
        val mv = voltageMv ?: return null
        val currentRaw = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        }.getOrDefault(0)
        val absCurrent = abs(currentRaw.toLong())
        if (absCurrent <= 0L || absCurrent == Int.MIN_VALUE.toLong()) return null
        val amps = if (absCurrent > 25_000L) absCurrent / 1_000_000f else absCurrent / 1_000f
        val watts = amps * (mv / 1_000f)
        return watts.takeIf { it in 2.5f..160f }
    }

    private fun handleRingerModeChanged(intent: Intent) {
        val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)
        if (mode < 0) return
        if (lastRingerMode == -1 || mode == lastRingerMode) {
            lastRingerMode = mode
            return
        }
        lastRingerMode = mode
        if (!settingsRepository.settings.value.forIslandRendering().ringerAlertsEnabled) return

        val now = clock.elapsedRealtime()
        if (now - lastRingerAlertElapsedMs < 320L) return
        lastRingerAlertElapsedMs = now

        val kind = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> ConnectivityEventKind.RINGER_SILENT
            AudioManager.RINGER_MODE_VIBRATE -> ConnectivityEventKind.RINGER_VIBRATE
            else -> ConnectivityEventKind.RINGER_NORMAL
        }
        _connectivityEvent.value = IslandActivity.Connectivity(
            eventId = "ringer_${kind.name}_$now",
            kind = kind,
            deviceName = null,
            batteryPercent = null,
            alertUntilElapsedMs = now + 2_600L,
            isPersistentActive = false
        )
    }

    private fun handleVolumeChanged(intent: Intent) {
        val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
        if (stream != AudioManager.STREAM_MUSIC) return
        val am = audioManager ?: return
        val cur = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
        val max = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(15)
        if (cur < 0 || max <= 0) return
        if (lastMediaVolumeIndex == -1 || cur == lastMediaVolumeIndex) {
            lastMediaVolumeIndex = cur
            return
        }
        lastMediaVolumeIndex = cur
        val pct = ((cur.toFloat() / max.toFloat()) * 100f).toInt().coerceIn(0, 100)
        onMediaVolumeChanged(pct)
        if (!settingsRepository.settings.value.forIslandRendering().volumeHudEnabled) return
        if (!_isScreenInteractive.value) return

        val now = clock.elapsedRealtime()
        // Keep stable eventId "volume_hud" so consecutive button clicks glide smoothly without flickering
        _connectivityEvent.value = IslandActivity.Connectivity(
            eventId = "volume_hud",
            kind = ConnectivityEventKind.VOLUME_CHANGED,
            deviceName = activeAudioRouteLabel(am),
            batteryPercent = pct,
            alertUntilElapsedMs = now + 2_150L,
            isPersistentActive = false
        )
    }

    private fun activeAudioRouteLabel(am: AudioManager): String? = runCatching {
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val bt = outputs.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        if (bt != null) {
            return@runCatching bt.productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL }
                ?: "Bluetooth"
        }
        val wired = outputs.firstOrNull { isWiredHeadset(it.type) }
        if (wired != null) return@runCatching "Headphones"
        null
    }.getOrNull()

    private fun handleDndChanged() {
        val filter = runCatching { notificationManager?.currentInterruptionFilter ?: -1 }.getOrDefault(-1)
        if (filter <= 0) return
        if (lastDndFilter == -1 || filter == lastDndFilter) {
            lastDndFilter = filter
            return
        }
        val wasDnd = lastDndFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        val isDnd = filter != NotificationManager.INTERRUPTION_FILTER_ALL
        lastDndFilter = filter
        if (wasDnd == isDnd) return
        if (!settingsRepository.settings.value.forIslandRendering().dndAlertsEnabled) return

        val now = clock.elapsedRealtime()
        val kind = if (isDnd) ConnectivityEventKind.DND_ON else ConnectivityEventKind.DND_OFF
        _connectivityEvent.value = IslandActivity.Connectivity(
            eventId = "dnd_${kind.name}_$now",
            kind = kind,
            deviceName = null,
            batteryPercent = null,
            alertUntilElapsedMs = now + 2_700L,
            isPersistentActive = false
        )
    }

    private fun handleBtBatteryChanged(intent: Intent) {
        val device = extractBluetoothDevice(intent) ?: return
        val level = intent.getIntExtra(EXTRA_BT_BATTERY_LEVEL, -1)
        val addr = runCatching { device.address }.getOrNull() ?: return
        if (level in 0..100) {
            btBatteryLevels[addr] = level
            val cur = _connectivityEvent.value
            if (cur != null && cur.kind == ConnectivityEventKind.BLUETOOTH_CONNECTED) {
                _connectivityEvent.value = cur.copy(batteryPercent = level)
            }
        }
    }

    private fun handleBluetoothIntent(intent: Intent) {
        val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
        val prev = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1)
        if (state == prev) return

        val device = extractBluetoothDevice(intent)
        val deviceName = readBluetoothNameSafely(device)
        val btPct = readBluetoothBatterySafely(device)

        when (state) {
            BluetoothProfile.STATE_CONNECTED -> {
                onHeadphoneRouteChanged()
                emitConnectivity(
                    kind = ConnectivityEventKind.BLUETOOTH_CONNECTED,
                    deviceName = deviceName,
                    batteryPercent = btPct,
                    durationMs = 4_600L
                )
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
                onHeadphoneRouteChanged()
                emitConnectivity(
                    kind = ConnectivityEventKind.BLUETOOTH_DISCONNECTED,
                    deviceName = deviceName,
                    batteryPercent = null,
                    durationMs = 3_200L
                )
            }
        }
    }

    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    @SuppressLint("MissingPermission")
    private fun readBluetoothNameSafely(device: BluetoothDevice?): String? {
        if (device == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return null
        }
        return runCatching {
            val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                device.alias?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            alias ?: device.name
        }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun readBluetoothBatterySafely(device: BluetoothDevice?): Int? {
        val addr = runCatching { device?.address }.getOrNull() ?: return null
        btBatteryLevels[addr]?.let { return it }
        return runCatching {
            val method = BluetoothDevice::class.java.getMethod("getBatteryLevel")
            val pct = method.invoke(device) as? Int ?: -1
            pct.takeIf { it in 0..100 }?.also { btBatteryLevels[addr] = it }
        }.getOrNull()
    }

    private fun emitConnectivity(
        kind: ConnectivityEventKind,
        deviceName: String?,
        batteryPercent: Int?,
        durationMs: Long
    ) {
        if (!settingsRepository.settings.value.forIslandRendering().connectivityAlertsEnabled) return
        val now = clock.elapsedRealtime()
        _connectivityEvent.value = IslandActivity.Connectivity(
            eventId = "conn_${kind.name}_$now",
            kind = kind,
            deviceName = deviceName,
            batteryPercent = batteryPercent,
            alertUntilElapsedMs = now + durationMs,
            isPersistentActive = false
        )
    }

    private fun isWiredHeadset(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET

    private companion object {
        const val ACTION_BT_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BT_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
        const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    }
}
