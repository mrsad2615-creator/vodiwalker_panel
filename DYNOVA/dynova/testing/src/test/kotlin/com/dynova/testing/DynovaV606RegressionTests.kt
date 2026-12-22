package com.dynova.testing

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import com.dynova.battery.AndroidBatteryConnectivityMonitor
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.*
import com.dynova.overlay.TestScenario
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DynovaV606RegressionTests {
    @Test fun unplugPreservesVolumeAndBothSlots() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, false)
        val c = h.deps.coordinator
        val monitor = AndroidBatteryConnectivityMonitor(ApplicationProvider.getApplicationContext<Context>(),
            CoroutineScope(Dispatchers.Unconfined), c.clock, c.settingsRepository, c.diagnostics)
        val method = monitor.javaClass.getDeclaredMethod("handleBatteryIntent", Intent::class.java).apply { isAccessible = true }
        fun battery(plugged: Boolean) = Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, 70).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_STATUS, if (plugged) BatteryManager.BATTERY_STATUS_CHARGING else BatteryManager.BATTERY_STATUS_DISCHARGING)
            .putExtra(BatteryManager.EXTRA_PLUGGED, if (plugged) BatteryManager.BATTERY_PLUGGED_AC else 0)
        method.invoke(monitor, battery(false))
        method.invoke(monitor, battery(true))
        val now = c.clock.elapsedRealtime()
        val volume = IslandActivity.Connectivity("volume", ConnectivityEventKind.VOLUME_CHANGED, null, 45, now + 5000)
        val field = monitor.javaClass.getDeclaredField("_connectivityEvent").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(monitor) as MutableStateFlow<IslandActivity.Connectivity?>).value = volume
        val settings = DynovaSettings(multiIslandEnabled = true, multiIslandStyle = MultiIslandStyle.SPLIT_CAPSULE, volumeHudEnabled = true)
        fun result() = SmartPriorityEngine().arbitrate(SmartPriorityEngine.ArbitrationInput(
            settings, IslandDisplayState.COMPACT, false, false, now, 0,
            null, null, null, monitor.batteryState.value, monitor.connectivityEvent.value, emptyList()))
        val before = result()
        method.invoke(monitor, battery(false))
        val after = result()
        assertEquals(volume, monitor.connectivityEvent.value)
        assertFalse(monitor.batteryState.value!!.isCharging)
        assertTrue(monitor.batteryState.value!!.alertUntilElapsedMs > now)
        assertEquals(before.primaryActivity?.activityKey, after.primaryActivity?.activityKey)
        assertEquals(before.secondaryActivity?.activityKey, after.secondaryActivity?.activityKey)
        assertNotNull(after.secondaryActivity)
    }

    @Test fun dndControllerRefusesChangesWithoutNotificationPolicyAccess() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, false)
        val monitor = AndroidBatteryConnectivityMonitor(
            ApplicationProvider.getApplicationContext<Context>(),
            CoroutineScope(Dispatchers.Unconfined), h.deps.coordinator.clock,
            h.deps.coordinator.settingsRepository, h.deps.coordinator.diagnostics
        )
        if (!monitor.hasDndPolicyAccess()) {
            assertFalse("DND must not be changed without explicit special access", monitor.setDndEnabled(true))
        }
    }

    @Test fun tapOpensAndOutsideCloses() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, false)
        val c = h.deps.coordinator
        c.startTestScenario(TestScenario.CHARGING)
        c.onShortTap()
        assertEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        c.onOutsideTouch()
        assertNotEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        assertFalse(c.presentation.value.isMediumCard)
        c.stopTestMode()
    }

    @Test fun allScenariosOpenDirectlyInBothModes() {
        for (titanium in listOf(false, true)) {
            for (scenario in TestScenario.values().filter { it != TestScenario.INCOMING_CALL }) {
                val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
                h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = titanium))
                val c = h.deps.coordinator
                c.startTestScenario(scenario)
                c.onShortTap()
                assertEquals("$titanium $scenario opens", IslandDisplayState.EXPANDED, c.presentation.value.displayState)
                assertFalse(c.presentation.value.isMediumCard)
                c.onShortTap()
                assertNotEquals("$titanium $scenario closes", IslandDisplayState.EXPANDED, c.presentation.value.displayState)
                c.stopTestMode()
            }
        }
    }

    @Test fun incomingCallCanCollapseAndReopenDirectly() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        c.startTestScenario(TestScenario.INCOMING_CALL)
        assertEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        c.onShortTap()
        assertNotEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        c.onShortTap()
        assertEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        c.stopTestMode()
    }

}
