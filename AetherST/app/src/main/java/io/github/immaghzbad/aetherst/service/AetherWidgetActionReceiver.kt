package io.github.immaghzbad.aetherst.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.SystemClock
import io.github.immaghzbad.aetherst.MainActivity
import io.github.immaghzbad.aetherst.core.ConnectionController
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.shared.data.AetherConfigRepository
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import io.github.immaghzbad.aetherst.shared.model.ConnectionMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles app-widget commands behind a non-exported manifest boundary.
 * The exported AppWidgetProvider receives only the system widget lifecycle/update broadcasts.
 */
class AetherWidgetActionReceiver : BroadcastReceiver() {
    companion object {
        private const val DEBOUNCE_MS = 800L
        private val lastClickAt = mutableMapOf<String, Long>()

        internal fun clearDebounceForWidgetIds(widgetIds: IntArray) {
            val markers = widgetIds.map { "aether://widget/$it/" }
            synchronized(lastClickAt) {
                lastClickAt.keys.filter { key -> markers.any(key::contains) }.forEach { key -> lastClickAt.remove(key) }
            }
        }

        internal fun clearDebounce() {
            synchronized(lastClickAt) { lastClickAt.clear() }
        }

        private fun shouldAccept(action: String, intent: Intent): Boolean {
            val key = "$action:${intent.getStringExtra("protocol") ?: "toggle"}:${intent.dataString.orEmpty()}"
            val now = SystemClock.elapsedRealtime()
            synchronized(lastClickAt) {
                val last = lastClickAt[key] ?: 0L
                if (now - last < DEBOUNCE_MS) return false
                lastClickAt[key] = now
                return true
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != AetherWidgetProvider.ACTION_TOGGLE && action != AetherWidgetProvider.ACTION_CHANGE_PROTOCOL) return
        if (!shouldAccept(action, intent)) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = AetherConfigRepository.getInstance(getSettings(PlatformContext(context)))
                when (action) {
                    AetherWidgetProvider.ACTION_TOGGLE -> toggleConnection(context, repository)
                    AetherWidgetProvider.ACTION_CHANGE_PROTOCOL -> changeProtocol(context, intent, repository)
                }
            } catch (error: Exception) {
                LogRepository.w("[Widget] command $action failed: ${error.localizedMessage}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun toggleConnection(context: Context, repository: AetherConfigRepository) {
        if (!repository.isOnboardingComplete.value) {
            launchMainActivity(context)
            return
        }
        val config = repository.config.value
        if (config.connectionMode == ConnectionMode.TUNNEL && VpnService.prepare(context) != null) {
            launchMainActivity(context)
            return
        }
        val status = ConnectionController.status.value
        if (status.isTransitioning()) return

        when (status) {
            ConnectionStatus.RUNNING, ConnectionStatus.RECONNECTING -> {
                if (config.connectionMode == ConnectionMode.TUNNEL) {
                    AetherVpnService.stopVpn(context)
                } else {
                    AetherProxyService.stopProxy(context)
                }
            }
            ConnectionStatus.STOPPED, ConnectionStatus.ERROR, ConnectionStatus.FAILED -> {
                if (config.connectionMode == ConnectionMode.TUNNEL) {
                    AetherVpnService.startVpn(context)
                } else {
                    AetherProxyService.startProxy(context)
                }
            }
            else -> Unit
        }
    }

    private suspend fun changeProtocol(context: Context, intent: Intent, repository: AetherConfigRepository) {
        val protocolName = intent.getStringExtra("protocol") ?: return
        val nextProtocol = runCatching { AetherProtocol.valueOf(protocolName) }.getOrNull() ?: return
        val currentConfig = repository.config.value
        if (currentConfig.protocol == nextProtocol) return

        val status = ConnectionController.status.value
        if (status.isTransitioning()) return

        repository.updateConfig(currentConfig.copy(protocol = nextProtocol))
        if (status == ConnectionStatus.RUNNING || status == ConnectionStatus.RECONNECTING) {
            if (currentConfig.connectionMode == ConnectionMode.TUNNEL) {
                AetherVpnService.restartVpn(context)
            } else {
                AetherProxyService.restartProxy(context)
            }
        }
        AetherWidgetProvider.updateAllWidgets(context)
    }

    private fun ConnectionStatus.isTransitioning(): Boolean =
        this == ConnectionStatus.STARTING ||
            this == ConnectionStatus.VALIDATING ||
            this == ConnectionStatus.DATAPLANE_VALIDATED ||
            this == ConnectionStatus.SOCKS_READY ||
            this == ConnectionStatus.STOPPING

    private fun launchMainActivity(context: Context) {
        try {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(launchIntent)
        } catch (error: Exception) {
            LogRepository.w("[Widget] main activity launch failed: ${error.message}")
        }
    }
}
