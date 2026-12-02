package com.dynova.testing

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.dynova.domain.repository.ClockProvider
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class LunaSettingsTests {
    @Test fun lunaSettingsPersistAndSceneIsSanitized() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(context.filesDir, "luna-settings-test.preferences_pb").apply { delete() }
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        val clock = object : ClockProvider {
            override fun elapsedRealtime() = 1_000L
            override fun currentTimeMillis() = 100_000L
            override fun currentEpochDay() = 1L
        }
        try {
            val first = DynovaSettingsDataStore(context, scope, clock, store)
            first.update { it.copy(lunaVisible = false, lunaMotion = false, lunaScene = 99, compactWidthDp = 222) }
            val reloaded = DynovaSettingsDataStore(context, scope, clock, store)
            withTimeout(5000) { reloaded.initialLoadComplete.await() }
            assertFalse(reloaded.settings.value.lunaVisible)
            assertFalse(reloaded.settings.value.lunaMotion)
            assertEquals(2, reloaded.settings.value.lunaScene)
            assertEquals(222, reloaded.settings.value.compactWidthDp)
        } finally { scope.cancel(); file.delete() }
    }
}
