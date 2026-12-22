package com.dynova.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.PriorityCategory
import com.dynova.domain.repository.ClockProvider
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class SavedProfilesTests {
    private val clock = object : ClockProvider {
        override fun elapsedRealtime() = 1000L
        override fun currentTimeMillis() = 100_000L
        override fun currentEpochDay() = 1L
    }
    @Test fun createReopenApplyAndDeletePreservesMovieAndUnrelatedSettings() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val r = DynovaSettingsDataStore(ctx, scope, clock)
            withTimeout(5000) { r.initialLoadComplete.await() }
            r.savedProfiles.value.forEach { r.deleteSavedProfile(it.id) }
            r.update { it.copy(themeMode = DynovaThemeMode.CRYSTAL_WHITE, compactWidthDp = 225,
                titanium = it.titanium.copy(enabled = true, widthDp = 240, movieUntilEpochMs = 0),
                legacyAdditions = it.legacyAdditions.copy(movieUntilEpochMs = 0)) }
            assertTrue(r.saveCurrentProfile("Night"))
            val profile = withTimeout(5000) { r.savedProfiles.first { it.size == 1 } }.single()
            delay(300)
            val reopened = DynovaSettingsDataStore(ctx, scope, clock)
            withTimeout(5000) { reopened.initialLoadComplete.await() }
            assertEquals("Night", withTimeout(5000) { reopened.savedProfiles.first { it.isNotEmpty() } }.single().name)
            reopened.update { it.copy(themeMode = DynovaThemeMode.NOIR_GLASS, compactWidthDp = 180,
                focusModeEnabled = true, titanium = it.titanium.copy(enabled = false, movieUntilEpochMs = -1L),
                legacyAdditions = it.legacyAdditions.copy(movieUntilEpochMs = -1L)) }
            assertTrue(reopened.applySavedProfile(profile.id))
            assertEquals(DynovaThemeMode.CRYSTAL_WHITE, reopened.settings.value.themeMode)
            assertEquals(225, reopened.settings.value.compactWidthDp)
            assertTrue(reopened.settings.value.titanium.enabled)
            assertTrue(reopened.settings.value.focusModeEnabled)
            assertEquals(-1L, reopened.settings.value.titanium.movieUntilEpochMs)
            assertEquals(-1L, reopened.settings.value.legacyAdditions.movieUntilEpochMs)
            assertTrue(reopened.deleteSavedProfile(profile.id))
            assertFalse(reopened.deleteSavedProfile(profile.id))
            assertEquals(225, reopened.settings.value.compactWidthDp)
        } finally { scope.cancel() }
    }
    @Test fun invalidNamesAndMissingProfilesAreRejected() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DynovaSettingsDataStore(ApplicationProvider.getApplicationContext<Context>(), scope, clock)
            withTimeout(5000) { repo.initialLoadComplete.await() }
            assertFalse(repo.saveCurrentProfile("  "))
            assertFalse(repo.saveCurrentProfile("x".repeat(61)))
            assertFalse(repo.applySavedProfile("missing"))
            assertFalse(repo.deleteSavedProfile("missing"))
        } finally { scope.cancel() }
    }
    @Test fun extendedPresetRestoresActivityControlsAndEmptyQuickActions() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, clock)
            withTimeout(5000) { repo.initialLoadComplete.await() }
            repo.update { it.copy(quickActions = emptyList(), timerEnabled = false, supportLandscape = false,
                priorityOrder = it.priorityOrder.reversed(), excludedPackages = setOf("private.example")) }
            val exported = repo.exportPresetJson()
            val reopened = DynovaSettingsDataStore(ctx, scope, clock)
            withTimeout(5000) { reopened.initialLoadComplete.await() }
            assertTrue(reopened.settings.value.quickActions.isEmpty())
            reopened.update { it.copy(quickActions = com.dynova.domain.model.DynovaSettings.defaultQuickActions(),
                timerEnabled = true, supportLandscape = true, excludedPackages = setOf("unchanged.example")) }
            assertTrue(reopened.importPresetJson(exported))
            assertTrue(reopened.settings.value.quickActions.isEmpty())
            assertFalse(reopened.settings.value.timerEnabled)
            assertFalse(reopened.settings.value.supportLandscape)
            assertEquals(PriorityCategory.NOTIFICATION, reopened.settings.value.priorityOrder.first())
            assertEquals(setOf("unchanged.example"), reopened.settings.value.excludedPackages)
        } finally { scope.cancel() }
    }

}
