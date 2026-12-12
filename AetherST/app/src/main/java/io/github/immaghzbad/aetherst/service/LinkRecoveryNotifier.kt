package io.github.immaghzbad.aetherst.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.github.immaghzbad.aetherst.MainActivity
import io.github.immaghzbad.aetherst.R
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.shared.data.AetherConfigRepository
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.i18n.formatLinkNotice
import io.github.immaghzbad.aetherst.shared.i18n.getEffectiveStrings
import io.github.immaghzbad.aetherst.shared.model.ChainProvider
import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind

/** Posts localized recovery stages, so searching, no-route/backup, and a successful handoff stay distinct. */
internal object LinkRecoveryNotifier {
    private val lock = Any()
    private var lastPostedAt = 0L
    private val recoveryKinds = setOf(
        LinkNoticeKind.SEARCHING,
        LinkNoticeKind.NONE_FOUND,
        LinkNoticeKind.BRIDGED,
        LinkNoticeKind.PSIPHON_RETRYING,
        LinkNoticeKind.REPLACED,
    )

    fun show(context: Context, notice: LinkNotice) {
        if (notice.kind !in recoveryKinds) return
        if (!notice.isCurrent()) return
        val appContext = context.applicationContext
        val text = noticeText(appContext, notice) ?: return
        synchronized(lock) {
            if (notice.at <= lastPostedAt) return
            try {
                val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (manager.getNotificationChannel(AetherVpnService.ALERT_CHANNEL_ID) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            AetherVpnService.ALERT_CHANNEL_ID,
                            "AetherST Alerts",
                            NotificationManager.IMPORTANCE_HIGH,
                        ).apply {
                            description = "Notifications for route recovery and unexpected disconnections"
                            enableVibration(true)
                            enableLights(true)
                            setShowBadge(true)
                        },
                    )
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                val openApp = PendingIntent.getActivity(appContext, 0, Intent(appContext, MainActivity::class.java), flags)
                val notification = NotificationCompat.Builder(appContext, AetherVpnService.ALERT_CHANNEL_ID)
                    .setContentTitle(appContext.getString(R.string.app_name))
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setSmallIcon(R.drawable.ic_stat_aether)
                    .setAutoCancel(true)
                    .setContentIntent(openApp)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setTimeoutAfter(
                        if (notice.kind == LinkNoticeKind.NONE_FOUND || notice.kind == LinkNoticeKind.REPLACED) {
                            2 * 60_000L
                        } else {
                            0L
                        },
                    )
                    .setOnlyAlertOnce(true)
                    .setColor(0xFFFF9F0A.toInt())
                    .build()
                manager.notify(AetherVpnService.LINK_RECOVERY_NOTIFICATION_ID, notification)
                lastPostedAt = notice.at
                LogRepository.i("[VpnService] recovery status notification posted (${notice.kind})")
            } catch (e: Exception) {
                LogRepository.w("[VpnService] route-recovery alert could not be sent: ${e.message}")
            }
        }
    }

    fun cancel(context: Context) {
        runCatching {
            (context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .cancel(AetherVpnService.LINK_RECOVERY_NOTIFICATION_ID)
        }
    }

    private fun noticeText(context: Context, notice: LinkNotice): String? {
        val config = runCatching {
            AetherConfigRepository.getInstance(getSettings(PlatformContext(context))).config.value
        }.getOrNull() ?: return null
        val strings = getEffectiveStrings(config.appLanguage)
        val psiphonLayerActive = config.psiphonEnabled && !config.psiphonOnly &&
            config.chainProvider == ChainProvider.PSIPHON &&
            Bridge.dualLayerActive.value && Bridge.psiphonConnected.value
        return formatLinkNotice(notice, strings, psiphonLayerActive)
    }
}
