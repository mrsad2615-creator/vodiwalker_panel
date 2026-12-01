package ir.hadaf.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ir.hadaf.data.prefs.GraphicsQuality
import ir.hadaf.data.prefs.SettingsSnapshot
import ir.hadaf.di.AppContainer
import ir.hadaf.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The application-wide state that every screen needs. */
data class AppState(
    val settings: SettingsSnapshot = SettingsSnapshot(),
    val sessionCount: Int = 0,
    val baselineExercises: Int = 0,
    val ready: Boolean = false,
)

/**
 * Owns settings, the global session count, and the baseline marker.
 *
 * The splash is not a fixed delay: [AppState.ready] becomes true when the first real settings value
 * arrives from DataStore. A slower device therefore shows the splash a fraction longer, and a fast
 * device does not wait for a timer.
 */
class AppViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<AppState> = combine(
        container.settings.settings,
        container.sessionRepository.sessionCount(),
        container.database.profileDao().baselines(),
    ) { settings, sessionCount, baselines ->
        AppState(
            settings = settings,
            sessionCount = sessionCount,
            baselineExercises = baselines.count { !it.skipped },
            ready = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppState(),
    )

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { container.settings.setTheme(mode) }

    fun setLanguage(tag: String) = viewModelScope.launch { container.settings.setLanguage(tag) }

    fun setReduceMotion(reduce: Boolean) =
        viewModelScope.launch { container.settings.setReduceMotion(reduce) }

    fun setFollowSystemMotion(follow: Boolean) =
        viewModelScope.launch { container.settings.setFollowSystemMotion(follow) }

    fun setQuality(quality: GraphicsQuality) =
        viewModelScope.launch { container.settings.setQuality(quality) }

    fun setMusicVolume(value: Int) =
        viewModelScope.launch { container.settings.setMusicVolume(value) }

    fun setEffectsVolume(value: Int) =
        viewModelScope.launch { container.settings.setEffectsVolume(value) }

    fun setWeeklyGoal(goal: Int) = viewModelScope.launch { container.settings.setWeeklyGoal(goal) }

    fun completeOnboarding() = viewModelScope.launch { container.settings.setOnboarded(true) }

    fun skipBaseline() = viewModelScope.launch { container.settings.setBaselineSkipped(true) }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(AppViewModel::class.java)) {
                "unknown ViewModel ${modelClass.name}"
            }
            return AppViewModel(container) as T
        }
    }
}
