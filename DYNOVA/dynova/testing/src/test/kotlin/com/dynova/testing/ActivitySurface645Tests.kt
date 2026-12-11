package com.dynova.testing

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.activitySurfacePalette
import com.dynova.domain.model.*
import com.dynova.domain.repository.ClockProvider
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ActivitySurface645Tests {
    private val clock = object : ClockProvider {
        override fun elapsedRealtime() = 1_000L
        override fun currentTimeMillis() = 100_000L
        override fun currentEpochDay() = 1L
    }
    @Test fun palettesUseActivityIdentityExplicitChoiceAndAlbum() {
        val call = activitySurfacePalette(ActivityVisualCategory.CALL, ActivityAccent.AUTO)
        val timer = activitySurfacePalette(ActivityVisualCategory.TIMER, ActivityAccent.AUTO)
        assertNotEquals(call.primary, timer.primary)
        assertNotEquals(timer.primary, timer.secondary)
        assertEquals(DynovaIslandSignals.Coral, activitySurfacePalette(ActivityVisualCategory.BATTERY, ActivityAccent.AUTO, lowBattery = true).primary)
        assertEquals(DynovaIslandSignals.Cyan, activitySurfacePalette(ActivityVisualCategory.CALL, ActivityAccent.OCEAN).primary)
        assertEquals(DynovaIslandSignals.Rose, activitySurfacePalette(ActivityVisualCategory.MUSIC, ActivityAccent.AUTO, albumColor = DynovaIslandSignals.Rose).primary)
        ActivityVisualCategory.entries.forEach { category ->
            assertNotEquals(activitySurfacePalette(category, ActivityAccent.AUTO).primary,
                activitySurfacePalette(category, ActivityAccent.AUTO).secondary)
        }
    }
    @Test fun newSwitchMigratesOldSettingsAndRoundTripsPresetsAndDisk() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(ctx.filesDir, "activity-colors-645.preferences_pb").apply { delete() }
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, clock, store)
            withTimeout(5000) { repo.initialLoadComplete.await() }
            assertTrue(repo.settings.value.activityColorsEnabled)
            repo.update { it.copy(activityColorsEnabled = false, compactWidthDp = 246) }
            val saved = repo.exportPresetJson()
            val reopened = DynovaSettingsDataStore(ctx, scope, clock, store)
            withTimeout(5000) { reopened.initialLoadComplete.await() }
            assertFalse(reopened.settings.value.activityColorsEnabled)
            assertEquals(246, reopened.settings.value.compactWidthDp)
            reopened.update { it.copy(activityColorsEnabled = true) }
            assertTrue(reopened.importPresetJson(saved))
            assertFalse(reopened.settings.value.activityColorsEnabled)
            // Older presets do not silently reset the user's choice.
            assertTrue(reopened.importPresetJson("""{"dynovaPresetVersion":6,"compactWidthDp":240}"""))
            assertFalse(reopened.settings.value.activityColorsEnabled)
        } finally { scope.cancel(); file.delete() }
    }
}
