package com.dynova.testing

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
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
@Config(sdk = [31])
class LunaSettingsTests {
    @Test fun settingsPersistAndSceneIsClamped() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(ctx.filesDir, "luna-test.preferences_pb").apply { delete() }
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        val clock = object : ClockProvider {
            override fun elapsedRealtime() = 1000L
            override fun currentTimeMillis() = 100000L
            override fun currentEpochDay() = 1L
        }
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, clock, store)
            repo.update { it.copy(lunaVisible = false, lunaMotion = false, lunaScene = 99, compactWidthDp = 244) }
            val reloaded = DynovaSettingsDataStore(ctx, scope, clock, store)
            withTimeout(5000) { reloaded.initialLoadComplete.await() }
            assertFalse(reloaded.settings.value.lunaVisible)
            assertFalse(reloaded.settings.value.lunaMotion)
            assertEquals(2, reloaded.settings.value.lunaScene)
            assertEquals(244, reloaded.settings.value.compactWidthDp)
        } finally { scope.cancel(); file.delete() }
    }
}
