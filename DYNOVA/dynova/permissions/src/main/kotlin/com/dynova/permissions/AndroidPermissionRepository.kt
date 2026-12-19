package com.dynova.permissions

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.dynova.domain.model.PermissionSnapshot
import com.dynova.domain.repository.PermissionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Centralized Android runtime & special-access permission inspector + safe Settings router.
 *
 * v3.0 Multi-Engine coverage:
 * - Engine W1 (Super Status-Bar Overlay): AccessibilityService enabled + connected state + highlighted Settings intent
 * - Engine W2 (Safe Floating Overlay): Settings.canDrawOverlays state + Settings intent
 * - Engines M1/M2 (Music + Notifications): NotificationListenerService enabled + connected state
 * - Android 13+ Restricted Settings shortcut (App Details) + OEM background optimization check
 */
class AndroidPermissionRepository(
    context: Context,
    private val notificationListenerComponent: ComponentName,
    private val accessibilityOverlayComponent: ComponentName,
    private val isListenerConnectedProvider: () -> Boolean = { false }
) : PermissionRepository {

    private val appContext = context.applicationContext
    private val listenerConnectedFlag = AtomicBoolean(false)
    private val accessibilityConnectedFlag = AtomicBoolean(false)

    private val _permissions = MutableStateFlow(computeSnapshot())
    override val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    override fun refresh() {
        _permissions.value = computeSnapshot()
    }

    fun markNotificationListenerConnected(connected: Boolean) {
        listenerConnectedFlag.set(connected)
        _permissions.value = computeSnapshot()
    }

    fun markAccessibilityOverlayConnected(connected: Boolean) {
        accessibilityConnectedFlag.set(connected)
        _permissions.value = computeSnapshot()
    }

    private fun computeSnapshot(): PermissionSnapshot {
        val overlay = Settings.canDrawOverlays(appContext)
        val a11yConnected = accessibilityConnectedFlag.get()
        val a11yEnabled = isAccessibilityOverlayEnabled() || a11yConnected
        val notifEnabled = isNotificationListenerEnabled()
        val notifConnected = (listenerConnectedFlag.get() || isListenerConnectedProvider()) && notifEnabled
        val postReq = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val postGranted = isPostNotificationsGranted()
        val btSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val btGranted = isBluetoothConnectGranted()
        val batteryIgnored = isIgnoringBatteryOptimizations()
        val mfr = Build.MANUFACTURER.orEmpty()
        val rawOem = "$mfr ${Build.BRAND.orEmpty()}".lowercase()
        val restrictedOem = listOf(
            "xiaomi", "redmi", "poco", "samsung", "oppo", "realme",
            "oneplus", "huawei", "honor", "vivo", "iqoo", "nothing"
        ).any { rawOem.contains(it) }

        return PermissionSnapshot(
            overlayGranted = overlay,
            accessibilityOverlayEnabled = a11yEnabled,
            accessibilityOverlayConnected = a11yConnected,
            notificationListenerEnabled = notifEnabled,
            notificationListenerConnected = notifConnected,
            postNotificationsGranted = postGranted,
            postNotificationsRequired = postReq,
            bluetoothConnectGranted = btGranted,
            bluetoothConnectSupported = btSupported,
            readPhoneStateGranted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
            answerPhoneCallsGranted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED,
            ignoringBatteryOptimizations = batteryIgnored,
            manufacturer = mfr.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() },
            model = Build.MODEL.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            isRestrictedOem = restrictedOem
        )
    }

    fun isAccessibilityOverlayEnabled(): Boolean {
        val enabled = runCatching {
            Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull().orEmpty()
        if (enabled.isBlank()) return false

        val expectedPkg = accessibilityOverlayComponent.packageName
        val expectedClass = accessibilityOverlayComponent.className
        return enabled.split(':').any { entry ->
            val parsed = ComponentName.unflattenFromString(entry.trim())
            parsed != null &&
                parsed.packageName == expectedPkg &&
                parsed.className == expectedClass
        }
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null) {
            runCatching {
                return nm.isNotificationListenerAccessGranted(notificationListenerComponent)
            }
        }
        val flat = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        if (flat.isBlank()) return false
        val targetFull = notificationListenerComponent.flattenToString()
        val targetShort = notificationListenerComponent.flattenToShortString()
        return flat.split(':').any { it == targetFull || it == targetShort }
    }

    private fun isPostNotificationsGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.areNotificationsEnabled() ?: true
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(appContext.packageName) }.getOrDefault(false)
    }

    private fun isBluetoothConnectGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    // --- Safe System Settings Launchers ---

    companion object {
        private fun launchSafe(context: Context, intent: Intent): Boolean = runCatching {
            if (context !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        fun openAccessibilitySettings(context: Context, component: ComponentName? = null): Boolean {
            if (component != null) {
                val flat = component.flattenToString()
                val highlight = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    val args = Bundle().apply { putString(":settings:fragment_args_key", flat) }
                    putExtra(":settings:fragment_args_key", flat)
                    putExtra(":settings:show_fragment_args", args)
                }
                if (launchSafe(context, highlight)) return true
            }
            return launchSafe(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        fun openOverlaySettings(context: Context): Boolean {
            val direct = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            if (launchSafe(context, direct)) return true
            if (launchSafe(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))) return true
            return openAppDetailsSettings(context)
        }

        fun openNotificationListenerSettings(context: Context, component: ComponentName): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                    putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        component.flattenToString()
                    )
                }
                if (launchSafe(context, detail)) return true
            }
            if (launchSafe(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) return true
            return openAppDetailsSettings(context)
        }

        fun openBatteryOptimizationSettings(context: Context): Boolean {
            if (launchSafe(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) return true
            return openAppDetailsSettings(context)
        }

        fun openAppDetailsSettings(context: Context): Boolean {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
            return launchSafe(context, intent)
        }
    }
}
