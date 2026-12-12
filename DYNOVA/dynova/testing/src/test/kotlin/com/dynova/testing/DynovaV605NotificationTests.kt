package com.dynova.testing

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.dynova.core.*
import com.dynova.data.NotificationHistoryStore
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.*
import com.dynova.media.DynovaMediaEngine
import com.dynova.notifications.CallActionLabels
import com.dynova.notifications.DynovaNotificationEngine
import com.dynova.notifications.DynovaNotificationListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DynovaV605NotificationTests {
    private data class Harness(val context: Context, val engine: DynovaNotificationEngine,
        val listener: DynovaNotificationListenerService, val settings: DynovaSettings, val clock: SystemClockProvider)
    private fun harness(): Harness {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fake = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, false)
        fake.settingsFlow.value = fake.settingsFlow.value.copy(notificationHistoryEnabled = false)
        val repo = fake.deps.coordinator.settingsRepository
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val clock = SystemClockProvider()
        val diag = InMemoryDiagnosticsLogger(clock)
        val artwork = ArtworkMemoryCache()
        val component = ComponentName(ctx, DynovaNotificationListenerService::class.java)
        val media = DynovaMediaEngine(ctx, component, scope, clock, repo, artwork, HapticEngine(ctx), diag)
        val engine = DynovaNotificationEngine(ctx, component, scope, clock, repo,
            NotificationHistoryStore(ctx, scope), media, artwork, diag)
        DynovaNotificationListenerService.registerEngine(engine)
        val listener = Robolectric.buildService(DynovaNotificationListenerService::class.java).create().get()
        return Harness(ctx, engine, listener, fake.settingsFlow.value, clock)
    }
    private fun posted(h: Harness, n: Notification, id: Int = 1): StatusBarNotification =
        StatusBarNotification("com.google.android.apps.messaging", "com.google.android.apps.messaging", id, null,
            10042, 123, 0, n, Process.myUserHandle(), System.currentTimeMillis())
    private fun pi(h: Harness, action: String, id: Int): PendingIntent = PendingIntent.getBroadcast(h.context, id,
        Intent(action).setPackage(h.context.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    @Test fun cellularFallbackRespectsPermissionAndNeverDeclinesAnUnknownCall() {
        val shadowApp = org.robolectric.shadows.ShadowApplication.getInstance()
        shadowApp.denyPermissions(android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.ANSWER_PHONE_CALLS)
        val h = harness()
        val phone = h.context.getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
        org.robolectric.Shadows.shadowOf(phone).setCallState(android.telephony.TelephonyManager.CALL_STATE_RINGING)
        h.engine.refreshSystemCallAccess()
        assertNull(h.engine.activeCall.value)
        shadowApp.grantPermissions(android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.ANSWER_PHONE_CALLS)
        h.engine.refreshSystemCallAccess()
        val call = requireNotNull(h.engine.activeCall.value)
        assertEquals(CallStatus.INCOMING, call.callStatus)
        assertNull(call.callerLabel)
        assertTrue(call.canAnswer)
        assertFalse(call.canEnd)
        assertFalse(h.engine.endActiveCall())
        shadowApp.denyPermissions(android.Manifest.permission.READ_PHONE_STATE)
        h.engine.refreshSystemCallAccess()
        assertNull(h.engine.activeCall.value)
    }

    @Test fun smsFromListenerReachesArbitrationEvenWhileDemoIsRunning() {
        val h = harness()
        val n = Notification.Builder(h.context, "messages").setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("علی").setContentText("سلام، رسیدی؟").setCategory(Notification.CATEGORY_MESSAGE).build()
        h.listener.onNotificationPosted(posted(h, n))
        val parsed = h.engine.activeNotifications.value.single()
        assertEquals("علی", parsed.title)
        assertEquals("سلام، رسیدی؟", parsed.body)
        val fakeDemo = IslandActivity.Notification("demo", "demo", "Demo", "demo", "demo", postTimeMs = 1,
            alertUntilElapsedMs = Long.MAX_VALUE, isContentRedacted = false, forceCompactOnly = false,
            priorityBoost = false, canOpen = false, isTestSimulation = true)
        val result = SmartPriorityEngine().arbitrate(SmartPriorityEngine.ArbitrationInput(
            h.settings, IslandDisplayState.COMPACT, false, false, h.clock.elapsedRealtime(), 0,
            null, null, null, null, null, listOf(parsed), testActivities = listOf(fakeDemo)))
        assertEquals(parsed.notificationKey, (result.primaryActivity as IslandActivity.Notification).notificationKey)
        assertNotEquals(IslandDisplayState.HIDDEN, result.displayState)
    }
    @Test fun blankNotificationExtrasDoNotHideSmsTextFallback() {
        val h = harness()
        val n = Notification.Builder(h.context, "messages").setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Alice").setContentText("message").build()
        n.extras.putCharSequence(Notification.EXTRA_BIG_TEXT, " ")
        h.listener.onNotificationPosted(posted(h, n, 2))
        assertEquals("message", h.engine.activeNotifications.value.single().body)
    }
    @Test fun callStyleDispatchDoesNotPretendRemoteCallStateChanged() {
        val h = harness()
        val answer = pi(h, "test.answer", 1)
        val decline = pi(h, "test.decline", 2)
        val n = Notification.Builder(h.context, "calls").setSmallIcon(android.R.drawable.ic_menu_call)
            .setStyle(Notification.CallStyle.forIncomingCall(Person.Builder().setName("Ali").build(), decline, answer)).build()
        h.listener.onNotificationPosted(posted(h, n, 3))
        val call = requireNotNull(h.engine.activeCall.value)
        assertEquals(CallStatus.INCOMING, call.callStatus)
        assertTrue(call.canAnswer)
        assertTrue(call.canEnd)
        assertTrue(h.engine.answerActiveCall())
        assertEquals(CallStatus.INCOMING, h.engine.activeCall.value?.callStatus)
        assertTrue(h.engine.endActiveCall())
        assertNotNull(h.engine.activeCall.value)
        h.listener.onNotificationRemoved(posted(h, n, 3))
        assertNull(h.engine.activeCall.value)
    }
    @Test fun openIntentAloneNeverPretendsToAnswerCall() {
        val h = harness()
        val n = Notification.Builder(h.context, "calls").setSmallIcon(android.R.drawable.ic_menu_call)
            .setCategory(Notification.CATEGORY_CALL).setContentTitle("Call")
            .setContentIntent(pi(h, "test.open", 4)).build()
        n.extras.putInt("android.callType", 1)
        h.listener.onNotificationPosted(posted(h, n, 4))
        val call = requireNotNull(h.engine.activeCall.value)
        assertTrue(call.canOpenCall)
        assertFalse(call.canAnswer)
        assertFalse(h.engine.answerActiveCall())
        assertEquals(CallStatus.INCOMING, h.engine.activeCall.value?.callStatus)
    }
    @Test fun ambiguousSubstringsAreNeverMappedToCallActions() {
        assertFalse(CallActionLabels.isEnd("send message"))
        assertFalse(CallActionLabels.isAnswer("join meeting"))
        assertTrue(CallActionLabels.isAnswer("پاسخ به تماس"))
        assertTrue(CallActionLabels.isEnd("قطع تماس"))
    }
}
