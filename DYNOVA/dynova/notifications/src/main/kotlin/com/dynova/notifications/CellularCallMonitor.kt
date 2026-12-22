package com.dynova.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.IslandActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Optional cellular ringing fallback. It never reads or stores the caller's number. */
internal class CellularCallMonitor(context: Context) {
    private val context = context.applicationContext
    private val phone = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
    private var registered = false
    private var ringing = false
    private val _call = MutableStateFlow<IslandActivity.Call?>(null)
    val call: StateFlow<IslandActivity.Call?> = _call.asStateFlow()

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            // Do not trust the broadcast payload: it can be spoofed. Query the system state.
            @Suppress("DEPRECATION")
            val realRinging = runCatching { phone?.callState == TelephonyManager.CALL_STATE_RINGING }.getOrDefault(false)
            updateState(realRinging)
        }
    }

    fun refresh() {
        if (!granted(Manifest.permission.READ_PHONE_STATE)) {
            if (registered) runCatching { context.unregisterReceiver(receiver) }
            registered = false
            updateState(false)
            return
        }
        if (!registered) {
            registered = runCatching {
                ContextCompat.registerReceiver(context, receiver,
                    IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
                true
            }.getOrDefault(false)
        }
        // Query aggregate state after registration; the broadcast itself is not sticky.
        @Suppress("DEPRECATION")
        val current = runCatching { phone?.callState == TelephonyManager.CALL_STATE_RINGING }.getOrDefault(false)
        updateState(current)
    }

    internal fun updateState(isRinging: Boolean) {
        ringing = isRinging
        if (!isRinging || !granted(Manifest.permission.READ_PHONE_STATE)) {
            _call.value = null
            return
        }
        val dialer = runCatching { telecom?.defaultDialerPackage }.getOrNull().orEmpty()
        _call.value = IslandActivity.Call(
            callKey = FALLBACK_KEY, packageName = dialer, appName = "Phone",
            callerLabel = null, callStatus = CallStatus.INCOMING, callStartElapsedMs = null,
            isPrivateRedacted = false, canOpenCall = telecom != null,
            canAnswer = granted(Manifest.permission.ANSWER_PHONE_CALLS) && telecom != null,
            // TelecomManager.endCall can end another foreground call instead of rejecting
            // the ringing call. Do not expose it as a safe decline action.
            canEnd = false
        )
    }

    // Explicit runtime permission checks above each platform call plus SecurityException guard.
    @SuppressLint("MissingPermission")
    fun answer(): Boolean {
        if (!ringing || !granted(Manifest.permission.READ_PHONE_STATE) ||
            !granted(Manifest.permission.ANSWER_PHONE_CALLS)) return false
        @Suppress("DEPRECATION")
        val stillRinging = runCatching { phone?.callState == TelephonyManager.CALL_STATE_RINGING }.getOrDefault(false)
        if (!stillRinging) return false
        return runCatching {
            @Suppress("DEPRECATION")
            telecom?.acceptRingingCall() ?: return false
            true // Dispatch only; actual state comes from a later system callback.
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun open(): Boolean = runCatching {
        if (!granted(Manifest.permission.READ_PHONE_STATE)) return false
        val manager = telecom ?: return false
        manager.showInCallScreen(false)
        true
    }.getOrDefault(false)

    companion object { const val FALLBACK_KEY = "dynova:cellular-ringing" }
}
