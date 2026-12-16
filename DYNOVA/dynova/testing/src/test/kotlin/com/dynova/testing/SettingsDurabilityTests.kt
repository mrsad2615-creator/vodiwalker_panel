package com.dynova.testing

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.SettingsStorageStatus
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class SettingsDurabilityTests {
    private val clock = object : ClockProvider {
        override fun elapsedRealtime() = 1_000L
        override fun currentTimeMillis() = 100_000L
        override fun currentEpochDay() = 1L
    }
    @Test fun updateBeforeInitialLoadPreservesExistingPreferencesAndCommitsBeforeReturn() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(ctx.filesDir, "independent-settings-test.preferences_pb").apply { delete() }
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        try {
            val first = DynovaSettingsDataStore(ctx, scope, clock, store)
            first.update { it.copy(themeMode = DynovaThemeMode.CRYSTAL_WHITE, compactWidthDp = 244) }
            val second = DynovaSettingsDataStore(ctx, scope, clock, store)
            // No explicit await: the update waits for actual disk state before applying changes.
            second.update { it.copy(hapticsEnabled = false) }
            assertEquals(DynovaThemeMode.CRYSTAL_WHITE, second.settings.value.themeMode)
            assertEquals(244, second.settings.value.compactWidthDp)
            assertFalse(second.settings.value.hapticsEnabled)
            val third = DynovaSettingsDataStore(ctx, scope, clock, store)
            withTimeout(5000) { third.initialLoadComplete.await() }
            assertEquals(244, third.settings.value.compactWidthDp)
            assertFalse(third.settings.value.hapticsEnabled)
        } finally { scope.cancel(); file.delete() }
    }
    @Test fun unreadableStoreDoesNotReplaceOriginalWithDefaultsAndSignalsFailure() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var transforms = 0
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("unreadable") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                transforms++
                throw IOException("unreadable")
            }
        }
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, clock, broken)
            withTimeout(5000) { repo.initialLoadComplete.await() }
            repo.update { it.copy(compactWidthDp = 250) }
            assertEquals(SettingsStorageStatus.ERROR, repo.settingsStorageStatus.value)
            assertEquals(1, transforms)
            assertNotEquals(250, repo.settings.value.compactWidthDp)
            assertFalse(repo.importPresetJson("""{"dynovaPresetVersion":6,"compactWidthDp":250}"""))
        } finally { scope.cancel() }
    }
    @Test fun nonFiniteNumbersInImportedPresetAreSanitized() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(ctx.filesDir, "finite-settings-test.preferences_pb").apply { delete() }
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, clock, store)
            assertTrue(repo.importPresetJson("""{"dynovaPresetVersion":6,"glassOpacity":"NaN","glassBlurRadiusDp":"NaN","titanium":{"panel":"NaN","edge":"NaN"}}"""))
            assertTrue(repo.settings.value.glassOpacity.isFinite())
            assertTrue(repo.settings.value.glassBlurRadiusDp.isFinite())
            assertTrue(repo.settings.value.titanium.panelWidthFraction.isFinite())
            assertTrue(repo.settings.value.titanium.edgeIntensity.isFinite())
        } finally { scope.cancel(); file.delete() }
    }

    @Test fun equalizerPersistsAndRoundTripsWithoutChangingOtherSettings() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(ctx.filesDir, "equalizer-settings-test.preferences_pb").apply { delete() }
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        try {
            val first = DynovaSettingsDataStore(ctx, scope, clock, store)
            first.update { it.copy(musicEqEnabled = false, musicEqGains = listOf(30.0, -3.25, Double.NaN),
                musicLoudnessNormalize = false, musicLoudnessTarget = com.dynova.domain.engine.MusicLoudness.Target.CLUB,
                musicSpatialEnabled = false, musicSpatialDistance = .7f, compactWidthDp = 244) }
            val second = DynovaSettingsDataStore(ctx, scope, clock, store)
            withTimeout(5000) { second.initialLoadComplete.await() }
            assertEquals(listOf(12.0, -3.0, 0.0, 0.0, 0.0, 0.0), second.settings.value.musicEqGains)
            assertFalse(second.settings.value.musicEqEnabled)
            assertFalse(second.settings.value.musicLoudnessNormalize)
            assertEquals(com.dynova.domain.engine.MusicLoudness.Target.CLUB, second.settings.value.musicLoudnessTarget)
            assertFalse(second.settings.value.musicSpatialEnabled)
            assertEquals(.7f, second.settings.value.musicSpatialDistance, .001f)
            val exported = second.exportPresetJson()
            second.update { it.copy(musicEqEnabled = true, musicEqGains = List(6) { 0.0 }, musicLoudnessNormalize = true,
                musicLoudnessTarget = com.dynova.domain.engine.MusicLoudness.Target.QUIET, musicSpatialEnabled = true, musicSpatialDistance = 0f) }
            assertTrue(second.importPresetJson(exported))
            assertFalse(second.settings.value.musicEqEnabled)
            assertFalse(second.settings.value.musicLoudnessNormalize)
            assertEquals(com.dynova.domain.engine.MusicLoudness.Target.CLUB, second.settings.value.musicLoudnessTarget)
            assertEquals(listOf(12.0, -3.0, 0.0, 0.0, 0.0, 0.0), second.settings.value.musicEqGains)
            assertFalse(second.settings.value.musicSpatialEnabled)
            assertEquals(.7f, second.settings.value.musicSpatialDistance, .001f)
            assertEquals(244, second.settings.value.compactWidthDp)
        } finally { scope.cancel(); file.delete() }
    }

}
