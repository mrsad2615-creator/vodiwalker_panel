package com.dynova.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dynova.domain.model.*
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.repository.ClockProvider
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class TitaniumParityTests {
    private val clock = object : ClockProvider {
        override fun elapsedRealtime() = 1_000L
        override fun currentTimeMillis() = 100_000L
        override fun currentEpochDay() = 1L
    }
    @Test fun defaultsPreserveEarlierTitaniumProjectionAndRemainIndependent() {
        val legacy = DynovaSettings(multiIslandEnabled = false, multiIslandStyle = MultiIslandStyle.SPLIT_CAPSULE)
        val advanced = legacy.copy(titanium = TitaniumIslandSettings(enabled = true))
        assertTrue(advanced.forIslandRendering().multiIslandEnabled)
        assertEquals(MultiIslandStyle.SMART_CYCLE, advanced.forIslandRendering().multiIslandStyle)
        val changed = advanced.copy(titanium = advanced.titanium.copy(multiIslandEnabled = false, multiIslandStyle = MultiIslandStyle.SPLIT_CAPSULE,
            priorityOrder = TitaniumIslandSettings.defaultTitaniumPriorityOrder().reversed(), dndAlertsEnabled = false))
        assertFalse(changed.forIslandRendering().multiIslandEnabled)
        assertFalse(changed.forIslandRendering().dndAlertsEnabled)
        assertEquals(PriorityCategory.CONNECTIVITY, changed.forIslandRendering().priorityOrder.first())
        assertEquals(legacy.multiIslandStyle, changed.copy(titanium = changed.titanium.copy(enabled = false)).forIslandRendering().multiIslandStyle)
    }
    @Test fun incomingCallWinsEvenWhenCustomPriorityPlacesItLast() {
        val settings = DynovaSettings(titanium = TitaniumIslandSettings(enabled = true,
            priorityOrder = TitaniumIslandSettings.defaultTitaniumPriorityOrder().reversed())).forIslandRendering()
        val call = IslandActivity.Call("c", "phone", "Phone", "Caller", callStatus = CallStatus.INCOMING,
            callStartElapsedMs = null, isPrivateRedacted = false, canOpenCall = true, canAnswer = true, canEnd = false)
        val n = IslandActivity.Notification("n", "p", "Chat", "Hi", "Body", postTimeMs = 1L, alertUntilElapsedMs = 10_000L,
            isContentRedacted = false, forceCompactOnly = false, priorityBoost = true, canOpen = true)
        val result = SmartPriorityEngine().arbitrate(SmartPriorityEngine.ArbitrationInput(settings, IslandDisplayState.COMPACT,
            false, false, 1000L, 4, null, call, null, null, null, listOf(n)))
        assertTrue(result.primaryActivity is IslandActivity.Call)
    }
    @Test fun titaniumOptionsPersistAndSurvivePresetRoundTrip() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, clock)
            withTimeout(5000) { repo.initialLoadComplete.await() }
            val custom = TitaniumIslandSettings(enabled = true, multiIslandEnabled = false,
                multiIslandStyle = MultiIslandStyle.SPLIT_CAPSULE, priorityOrder = TitaniumIslandSettings.defaultTitaniumPriorityOrder().reversed(),
                dndAlertsEnabled = false, flashlightActivityEnabled = false, ringerAlertsEnabled = false)
            repo.update { it.copy(titanium = custom) }
            val preset = repo.exportPresetJson()
            val reopened = DynovaSettingsDataStore(ctx, scope, clock)
            withTimeout(5000) { reopened.initialLoadComplete.await() }
            assertEquals(custom, reopened.settings.value.titanium)
            reopened.update { it.copy(titanium = TitaniumIslandSettings()) }
            assertTrue(reopened.importPresetJson(preset))
            assertEquals(custom, reopened.settings.value.titanium)
        } finally { scope.cancel() }
    }
    @Test fun baseVisualProfileIsNotOverwrittenByModeLightAndMotionGates() {
        val profile = ActivityVisualProfile(lightEnabled = true, motionEnabled = true, lightMode = EdgeLightShowMode.VELVET_GLOW)
        val s = DynovaSettings(titanium = TitaniumIslandSettings(enabled = true, lightingEnabled = false, smallMotion = false),
            sizedActivityVisualProfiles = mapOf(ActivityVisualCategory.MUSIC to mapOf(IslandVisualSize.SMALL to profile)))
        assertEquals(profile, s.baseActivityProfileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.SMALL))
        assertFalse(s.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.SMALL).lightEnabled)
        assertFalse(s.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.SMALL).motionEnabled)
        assertEquals(EdgeLightShowMode.VELVET_GLOW, s.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.SMALL).lightMode)
        assertTrue(s.copy(titanium = s.titanium.copy(enabled = false)).profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.SMALL).lightEnabled)
    }

}
