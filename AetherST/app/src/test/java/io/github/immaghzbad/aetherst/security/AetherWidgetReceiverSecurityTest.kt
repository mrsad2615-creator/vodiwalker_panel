package io.github.immaghzbad.aetherst.security

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import io.github.immaghzbad.aetherst.service.AetherWidgetActionReceiver
import io.github.immaghzbad.aetherst.service.AetherWidgetProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AetherWidgetReceiverSecurityTest {
    @Test
    fun exportedWidgetProviderOnlyExposesTheAndroidWidgetUpdateAction() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val packageManager = context.packageManager
        val exportedInfo = packageManager.getReceiverInfo(
            ComponentName(context, AetherWidgetProvider::class.java),
            PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
        )
        val privateInfo = packageManager.getReceiverInfo(
            ComponentName(context, AetherWidgetActionReceiver::class.java),
            PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
        )

        assertTrue("Android's widget provider remains available to the system", exportedInfo.exported)
        assertFalse("widget commands must be handled only inside the app", privateInfo.exported)

        val updateReceivers = receiversFor(context.packageName, AppWidgetManager.ACTION_APPWIDGET_UPDATE)
        assertTrue(updateReceivers.contains(AetherWidgetProvider::class.java.name))

        listOf(AetherWidgetProvider.ACTION_TOGGLE, AetherWidgetProvider.ACTION_CHANGE_PROTOCOL).forEach { action ->
            val receivers = receiversFor(context.packageName, action)
            assertTrue("$action must resolve to the private receiver", receivers.contains(AetherWidgetActionReceiver::class.java.name))
            assertFalse("$action must not resolve to the exported provider", receivers.contains(AetherWidgetProvider::class.java.name))
        }
    }

    private fun receiversFor(packageName: String, action: String): Set<String> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return context.packageManager.queryBroadcastReceivers(
            Intent(action).setPackage(packageName),
            PackageManager.ResolveInfoFlags.of(PackageManager.GET_RESOLVED_FILTER.toLong()),
        ).mapNotNull { it.activityInfo?.name }.toSet()
    }
}
