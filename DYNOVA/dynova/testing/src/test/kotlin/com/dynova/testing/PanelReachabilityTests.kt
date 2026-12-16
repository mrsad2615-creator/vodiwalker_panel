package com.dynova.testing

import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Panel reachability.
 *
 * Written because a panel composable that exists in the source tree is not the same as a panel a
 * user can open. Earlier rounds added DND, ringer and accessory panels by reading the preview, with
 * no evidence that any of them could ever be reached: the expansion path, the arbitration engine and
 * the gesture routing are three separate gates between a live event and a drawn panel.
 *
 * Each test here walks that chain for one activity kind:
 *   event exists -> engine keeps it as primary -> a user-initiated EXPANDED request resolves to
 *   EXPANDED and keeps the same activity.
 *
 * What this does NOT prove: that Compose draws it, that it fits, that it looks like the preview.
 * Those need a device. This proves only reachability, which is the gate that was silently missing.
 */
class PanelReachabilityTests {

    private val engine = SmartPriorityEngine()

    private fun settings() = DynovaSettings(
        islandEnabled = true,
        notificationsEnabled = true,
        callsEnabled = true,
        musicEnabled = true,
        autoHideWhenIdle = true,
        dndAlertsEnabled = true,
        priorityOrder = DynovaSettings.defaultPriorityOrder()
    )

    private fun connectivity(kind: ConnectivityEventKind, until: Long = 60_000L) =
        IslandActivity.Connectivity(
            eventId = "evt-${kind.name}",
            kind = kind,
            deviceName = if (kind == ConnectivityEventKind.HEADPHONES_CONNECTED) "AirPods Pro" else null,
            batteryPercent = if (kind == ConnectivityEventKind.HEADPHONES_CONNECTED) 92 else null,
            alertUntilElapsedMs = until
        )

    private fun arbitrate(
        requested: IslandDisplayState,
        activity: IslandActivity,
        now: Long = 1_000L,
        liveSettings: DynovaSettings = settings()
    ): com.dynova.domain.model.IslandPresentation {
        val input = SmartPriorityEngine.ArbitrationInput(
            settings = liveSettings,
            requestedDisplayState = requested,
            showQuickActions = false,
            isDeviceLocked = false,
            nowElapsedMs = now,
            cycleIndex = 0,
            // Every activity slot is required at construction. A single live event fills exactly one
            // and leaves the others null, which is the coordinator's real shape.
            music = null, call = null, timer = null, battery = null, connectivity = null,
            notifications = emptyList(), testActivities = emptyList()
        )
        // Connectivity, call, timer, battery and music arrive through dedicated slots on the
        // arbitration input; there is no generic "current activity" parameter. Only test
        // simulations go through testActivities. Each branch therefore fills exactly one slot and
        // leaves the rest null, which is what the coordinator does for a single live event.
        val withEvent = when (activity) {
            is IslandActivity.Connectivity -> input.copy(
                music = null, call = null, timer = null, battery = null,
                connectivity = activity, notifications = emptyList(), testActivities = emptyList()
            )
            is IslandActivity.Call -> input.copy(
                music = null, call = activity, timer = null, battery = null,
                connectivity = null, notifications = emptyList(), testActivities = emptyList()
            )
            is IslandActivity.Timer -> input.copy(
                music = null, call = null, timer = activity, battery = null,
                connectivity = null, notifications = emptyList(), testActivities = emptyList()
            )
            is IslandActivity.Battery -> input.copy(
                music = null, call = null, timer = null, battery = activity,
                connectivity = null, notifications = emptyList(), testActivities = emptyList()
            )
            is IslandActivity.Music -> input.copy(
                music = activity, call = null, timer = null, battery = null,
                connectivity = null, notifications = emptyList(), testActivities = emptyList()
            )
            else -> input.copy(
                music = null, call = null, timer = null, battery = null,
                connectivity = null, notifications = emptyList(), testActivities = listOf(activity)
            )
        }
        return engine.arbitrate(withEvent)
    }

    // ------------------------------------------------------------------ DND

    @Test
    fun theDndEventSurvivesArbitrationSoItsPanelCanBeReached() {
        val dnd = connectivity(ConnectivityEventKind.DND_ON)
        val compact = arbitrate(IslandDisplayState.COMPACT, dnd)
        assertEquals("DND event must win the compact slot while its alert window is open",
            ConnectivityEventKind.DND_ON,
            (compact.primaryActivity as? IslandActivity.Connectivity)?.kind)

        // The user expands: the same activity must still be primary, or the DND panel never draws.
        val expanded = arbitrate(IslandDisplayState.EXPANDED, dnd)
        assertEquals("expanding must resolve to EXPANDED", IslandDisplayState.EXPANDED, expanded.displayState)
        assertEquals("the DND activity must survive the expansion, otherwise FocusIrisPanel is dead code",
            ConnectivityEventKind.DND_ON,
            (expanded.primaryActivity as? IslandActivity.Connectivity)?.kind)
    }

    @Test
    fun dndIsSuppressedWhenTheUserTurnedDndAlertsOff() {
        // The panel must not open for a setting the user disabled. This is the other half of
        // reachability: unreachable when it should be, reachable when it should be.
        val off = settings().copy(dndAlertsEnabled = false)
        val compact = arbitrate(IslandDisplayState.COMPACT, connectivity(ConnectivityEventKind.DND_ON),
            liveSettings = off)
        assertFalse("DND must not take the slot when dndAlertsEnabled is false",
            compact.primaryActivity is IslandActivity.Connectivity &&
                (compact.primaryActivity as IslandActivity.Connectivity).kind == ConnectivityEventKind.DND_ON)
    }

    // ------------------------------------------------------------------ ringer

    @Test
    fun allThreeRingerModesAreReachableAndOpenTheirPanel() {
        val modes = listOf(
            ConnectivityEventKind.RINGER_SILENT,
            ConnectivityEventKind.RINGER_VIBRATE,
            ConnectivityEventKind.RINGER_NORMAL
        )
        modes.forEach { mode ->
            val expanded = arbitrate(IslandDisplayState.EXPANDED, connectivity(mode))
            assertEquals("$mode must open the panel so RingerSelectorPanel can render",
                mode, (expanded.primaryActivity as? IslandActivity.Connectivity)?.kind)
        }
    }

    // ------------------------------------------------------------------ accessory

    @Test
    fun headphoneAndBluetoothConnectBothReachTheAccessoryPanel() {
        listOf(
            ConnectivityEventKind.HEADPHONES_CONNECTED,
            ConnectivityEventKind.BLUETOOTH_CONNECTED
        ).forEach { kind ->
            val expanded = arbitrate(IslandDisplayState.EXPANDED, connectivity(kind))
            assertEquals("$kind must open the accessory panel, otherwise AccessoryLinkPanel is dead code",
                kind, (expanded.primaryActivity as? IslandActivity.Connectivity)?.kind)
        }
    }

    // ------------------------------------------------------------------ battery

    @Test
    fun theBatteryPanelKeepsTheBatteryActivityWhenExpanded() {
        val battery = IslandActivity.Battery(
            percentage = 84, isCharging = true, isFull = false,
            plugType = com.dynova.domain.model.PlugType.AC,
            temperatureTenthsC = 315, voltageMv = null,
            chargingWatts = 45f, isLowBattery = false,
            alertUntilElapsedMs = 60_000L
        )
        val expanded = arbitrate(IslandDisplayState.EXPANDED, battery)
        assertTrue("battery must remain primary so the charging orb and gauge render",
            expanded.primaryActivity is IslandActivity.Battery)
    }

    // ------------------------------------------------------------------ timer

    @Test
    fun theTimerPanelKeepsTheTimerActivityWhenExpanded() {
        val timer = IslandActivity.Timer(
            timerId = "t1",
            mode = com.dynova.domain.model.TimerMode.COUNTDOWN,
            label = "Focus",
            totalDurationMs = 1_500_000L,
            targetElapsedMs = 1_500_000L,
            startElapsedMs = 0L,
            accumulatedMs = 0L,
            isRunning = true, isFinished = false, isFinishingSoon = false
        )
        val expanded = arbitrate(IslandDisplayState.EXPANDED, timer)
        assertTrue("timer must remain primary so the segment spine renders",
            expanded.primaryActivity is IslandActivity.Timer)
    }

    // ------------------------------------------------------------------ call

    @Test
    fun anIncomingCallAutoExpandsWithoutAUserTap() {
        val call = IslandActivity.Call(
            callKey = "c", packageName = "dialer", appName = "Phone",
            callerLabel = "آرش کاظمی",
            callStatus = com.dynova.domain.model.CallStatus.INCOMING,
            callStartElapsedMs = null,
            isPrivateRedacted = false,
            canOpenCall = true, canAnswer = true, canEnd = true
        )
        val auto = arbitrate(IslandDisplayState.COMPACT, call)
        assertEquals("an incoming call must expand on its own; the caller avatar only exists in the panel",
            IslandDisplayState.EXPANDED, auto.displayState)
        assertTrue("and the call must be the primary activity", auto.primaryActivity is IslandActivity.Call)
    }
}
