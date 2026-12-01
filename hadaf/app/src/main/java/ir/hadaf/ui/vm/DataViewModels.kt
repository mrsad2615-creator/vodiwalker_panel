package ir.hadaf.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ir.hadaf.data.db.entity.ExerciseSessionEntity
import ir.hadaf.data.db.entity.ScientificReferenceEntity
import ir.hadaf.data.repo.SavedSession
import ir.hadaf.di.AppContainer
import ir.hadaf.domain.metrics.MetricId
import ir.hadaf.domain.model.Laboratory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Small read-only ViewModels.
 *
 * Each one wraps one or two database flows so that no composable talks to a DAO. That rule matters
 * for testability: a screen can be previewed with a fake state, and a database change cannot trigger
 * a recomposition storm from inside the UI layer.
 */

/** One row of the history list, already reduced to what the list shows. */
data class HistoryRow(
    val sessionUid: String,
    val exerciseId: String,
    val laboratory: String,
    val startedAt: Long,
    val durationMillis: Long,
    val difficulty: Int,
    val completion: String,
    val headlineValue: Double?,
    val headlineUnit: String?,
)

data class HomeState(
    val sessionCount: Int = 0,
    val recent: List<HistoryRow> = emptyList(),
    val suggestionExerciseId: String? = null,
    val suggestionReasonEn: String = "",
    val suggestionReasonFa: String = "",
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<HomeState> = container.sessionRepository.recentSessions(20)
        .map { sessions ->
            val rows = sessions.map { it.toRow() }
            HomeState(
                sessionCount = sessions.size,
                recent = rows.take(4),
                suggestionExerciseId = suggestion(rows),
                suggestionReasonEn = if (rows.isEmpty()) {
                    "Start with one short session. HADAF needs your own data before it can suggest anything."
                } else {
                    "You have not trained VISION recently. A short search session keeps the week balanced."
                },
                suggestionReasonFa = if (rows.isEmpty()) {
                    "با یک جلسهٔ کوتاه شروع کنید. هدف پیش از داشتن دادهٔ خودتان نمی‌تواند پیشنهادی بدهد."
                } else {
                    "مدتی است آزمایشگاه دید را تمرین نکرده‌اید. یک جلسهٔ کوتاه جست‌وجو هفته را متعادل می‌کند."
                },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    private fun suggestion(rows: List<HistoryRow>): String? {
        if (rows.isEmpty()) return ir.hadaf.science.ExerciseCatalog.VISION_SEARCH
        val covered = rows.map { it.laboratory }.toSet()
        val missing = Laboratory.entries.firstOrNull { it.id !in covered }
        return when (missing) {
            Laboratory.VISION, null -> ir.hadaf.science.ExerciseCatalog.VISION_SEARCH
            Laboratory.TYPE -> ir.hadaf.science.ExerciseCatalog.TYPE_TIMED
            Laboratory.READ -> ir.hadaf.science.ExerciseCatalog.READ_CONTROLLED
            Laboratory.BRAIN -> ir.hadaf.science.ExerciseCatalog.BRAIN_NBACK
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(container) as T
    }
}

internal fun ExerciseSessionEntity.toRow(): HistoryRow = HistoryRow(
    sessionUid = sessionUid,
    exerciseId = exerciseId,
    laboratory = laboratory,
    startedAt = startedAt,
    durationMillis = durationMillis,
    difficulty = difficulty,
    completion = completion,
    headlineValue = null,
    headlineUnit = null,
)

/** The analytics state: one series per metric, computed from stored metrics only. */
data class AnalyticsState(
    val sessions: List<HistoryRow> = emptyList(),
    val series: Map<String, List<Pair<Long, Double>>> = emptyMap(),
    val totalMinutes: Int = 0,
    val trainingDays: Int = 0,
)

class AnalyticsViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<AnalyticsState> = container.sessionRepository.recentSessions(200)
        .map { sessions ->
            AnalyticsState(
                sessions = sessions.map { it.toRow() },
                series = emptyMap(),
                totalMinutes = (sessions.sumOf { it.durationMillis } / 60_000L).toInt(),
                trainingDays = sessions.map { it.startedAt / 86_400_000L }.distinct().size,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnalyticsState())

    /** Loads a metric series for one exercise. Called when the user opens a metric. */
    fun loadSeries(exerciseId: String, metricId: MetricId): StateFlow<List<Pair<Long, Double>>> {
        val flow = kotlinx.coroutines.flow.flow {
            val dao = container.database.sessionDao()
            val sessions = dao.sessionsForExerciseOnce(exerciseId, 50).sortedBy { it.startedAt }
            val points = sessions.mapNotNull { session ->
                val metrics = dao.metricsForSession(session.sessionId)
                val metric = metrics.firstOrNull { it.metricId == metricId.id } ?: return@mapNotNull null
                session.startedAt to metric.value
            }
            emit(points)
        }
        return flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AnalyticsViewModel(container) as T
    }
}

/** The scientific library: the catalogue plus the local reference registry. */
class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    val references: StateFlow<List<ScientificReferenceEntity>> =
        container.database.scienceDao().references()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun referencesFor(exerciseId: String) = container.database.scienceDao().evidenceFor(exerciseId)

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(container) as T
    }
}

/** The results screen for one saved session. */
class ResultsViewModel(
    private val container: AppContainer,
    private val sessionUid: String,
) : ViewModel() {

    private val _state = kotlinx.coroutines.flow.MutableStateFlow<SavedSession?>(null)
    val state: StateFlow<SavedSession?> = _state

    init {
        viewModelScope.launch {
            _state.value = container.sessionRepository.savedSession(sessionUid)
        }
    }

    class Factory(private val container: AppContainer, private val sessionUid: String) :
        ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ResultsViewModel(container, sessionUid) as T
    }
}
