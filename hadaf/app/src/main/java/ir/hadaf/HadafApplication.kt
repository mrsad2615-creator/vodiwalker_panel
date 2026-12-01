package ir.hadaf

import android.app.Application
import ir.hadaf.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The process entry point.
 *
 * Startup does exactly two things that can block: it builds the container (lazily, so nothing heavy
 * happens yet) and it launches the science seeding on a background dispatcher. The splash window is
 * already on screen at that point, so the first frame is never delayed by the database.
 *
 * Seeding is idempotent and runs on [Dispatchers.IO]. A failure is logged and swallowed: a missing
 * scientific registry must not stop a user from training.
 */
class HadafApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            runCatching { container.scienceSeeder.seedIfEmpty() }
                .onFailure { error ->
                    // No crash reporting is bundled: the application has no network permission.
                    // The failure is visible in logcat and in the scientific library empty state.
                    android.util.Log.e("HADAF", "science seeding failed", error)
                }
        }
    }
}
