package ir.hadaf.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ir.hadaf.di.AppContainer
import ir.hadaf.domain.metrics.ReadingPayloadParser
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.domain.model.SessionCompletion
import ir.hadaf.domain.model.SessionKind
import ir.hadaf.exercise.runtime.SessionRun
import ir.hadaf.exercise.runtime.TrialEventRecord
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.labs.read.ReadingContent
import ir.hadaf.labs.read.ReadingQuestion
import ir.hadaf.labs.read.ReadingResult
import ir.hadaf.labs.read.ReadingSession
import ir.hadaf.science.ExerciseCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** The steps of a reading session. Time is measured only while [ReadingPhase.READING]. */
enum class ReadingPhase { LOADING, INTRO, READING, QUESTIONS, RESULT, ERROR }

data class ReadingQuestionView(
    val index: Int,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
)

data class ReadingUiState(
    val phase: ReadingPhase = ReadingPhase.LOADING,
    val contentId: String = "",
    val title: String = "",
    val body: String = "",
    val difficulty: Int = 1,
    val source: String = "",
    val questions: List<ReadingQuestionView> = emptyList(),
    val answers: Map<Int, Int> = emptyMap(),
    val recallText: String = "",
    val result: ReadingResult? = null,
    val savedSessionUid: String? = null,
    val errorMessage: String? = null,
    val languageTag: String = "fa",
)

/**
 * Drives the READ laboratory.
 *
 * The clock starts when [beginReading] runs and stops in [openQuestions]. The question screen is not
 * reading time, and a user who thinks for a minute before answering is not punished for it in the
 * speed metric.
 *
 * The result is saved even when comprehension is low. A low score is a measurement, and hiding it
 * would bias the history toward good sessions.
 */
class ReadingViewModel(
    private val container: AppContainer,
    private val contentId: String,
    private val languageTag: String,
    private val kind: SessionKind = SessionKind.TRAINING,
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(ReadingUiState(contentId = contentId, languageTag = languageTag))
    val uiState: StateFlow<ReadingUiState> = state.asStateFlow()

    private var content: ReadingContent? = null
    private var readingStartMicros: Long = -1L
    private var readingMillis: Long = 0L

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        runCatching {
            val dao = container.database.scienceDao()
            val entity = dao.readingContentById(contentId)
                ?: dao.readingContentOnce(languageTag).firstOrNull()
                ?: error("The reading library is empty. The science assets did not load.")
            val questions = dao.questionsFor(entity.contentId)
            val keyPoints = json.decodeFromString(
                ListSerializer(KeyPointJson.serializer()),
                entity.keyPoints,
            )
            val content = ReadingContent(
                id = entity.contentId,
                language = entity.languageTag,
                titleEn = entity.titleEn,
                titleFa = entity.titleFa,
                bodyEn = entity.bodyEn,
                bodyFa = entity.bodyFa,
                questions = questions.map { question ->
                    ReadingQuestion(
                        promptEn = question.promptEn,
                        promptFa = question.promptFa,
                        optionsEn = json.decodeFromString(
                            ListSerializer(String.serializer()), question.optionsEn,
                        ),
                        optionsFa = json.decodeFromString(
                            ListSerializer(String.serializer()), question.optionsFa,
                        ),
                        correctIndex = question.correctIndex,
                        explanationEn = question.explanationEn,
                        explanationFa = question.explanationFa,
                    )
                },
                keyPoints = keyPoints.map {
                    ir.hadaf.labs.read.KeyPoint(
                        id = it.id,
                        ideaEn = it.ideaEn,
                        ideaFa = it.ideaFa,
                        acceptedKeywords = it.keywords.toSet(),
                    )
                },
                difficulty = entity.difficulty,
                wordCountEn = entity.wordCount,
                wordCountFa = entity.wordCount,
                sourceEn = entity.sourceEn,
                sourceFa = entity.sourceFa,
            )
            content
        }.onSuccess { loaded ->
            content = loaded
            val persian = languageTag == "fa"
            state.value = state.value.copy(
                phase = ReadingPhase.INTRO,
                contentId = loaded.id,
                title = if (persian) loaded.titleFa else loaded.titleEn,
                body = loaded.body(languageTag),
                difficulty = loaded.difficulty,
                source = if (persian) loaded.sourceFa else loaded.sourceEn,
                questions = loaded.questions.mapIndexed { index, question ->
                    ReadingQuestionView(
                        index = index,
                        prompt = if (persian) question.promptFa else question.promptEn,
                        options = if (persian) question.optionsFa else question.optionsEn,
                        correctIndex = question.correctIndex,
                        explanation = if (persian) question.explanationFa else question.explanationEn,
                    )
                },
            )
        }.onFailure { error ->
            state.value = state.value.copy(
                phase = ReadingPhase.ERROR,
                errorMessage = error.message ?: "The reading text could not be loaded.",
            )
        }
    }

    fun beginReading() {
        readingStartMicros = container.clock.nowNanos() / 1_000L
        state.value = state.value.copy(phase = ReadingPhase.READING)
    }

    fun openQuestions() {
        if (readingStartMicros < 0L) return
        val now = container.clock.nowNanos() / 1_000L
        readingMillis = ((now - readingStartMicros) / 1000L).coerceAtLeast(0L)
        readingStartMicros = -1L
        state.value = state.value.copy(phase = ReadingPhase.QUESTIONS)
    }

    fun answer(questionIndex: Int, optionIndex: Int) {
        state.value = state.value.copy(answers = state.value.answers + (questionIndex to optionIndex))
    }

    fun setRecall(text: String) {
        state.value = state.value.copy(recallText = text)
    }

    /** Scores comprehension and recall, saves the session, and shows the result. */
    fun submitAnswers() {
        val content = content ?: return
        if (state.value.phase != ReadingPhase.QUESTIONS) return
        val answers = state.value.questions.indices.map { state.value.answers[it] ?: -1 }
        val result = ReadingSession.analyze(
            content = content,
            language = languageTag,
            readingMillis = readingMillis.coerceAtLeast(1L),
            answers = answers,
            recallText = state.value.recallText.ifBlank { null },
        )
        state.value = state.value.copy(phase = ReadingPhase.RESULT, result = result)

        val payload = ReadingPayloadParser.encode(
            words = result.words,
            speedWpm = result.speedWpm,
            comprehensionPercent = result.comprehensionPercent,
            comprehensionTotal = result.comprehensionTotal,
            alignedReadingIndex = result.alignedReadingIndex,
            recallPercent = result.recallPercent,
            recallTotal = result.recallTotal,
        )
        val event = TrialEventRecord(
            trialIndex = 0,
            condition = "reading",
            difficulty = content.difficulty,
            stimulusMicros = 0L,
            responseMicros = readingMillis * 1000L,
            outcome = if (result.comprehensionPercent >= 50.0) {
                TrialOutcome.CORRECT
            } else {
                TrialOutcome.INCORRECT
            },
            valid = true,
            exclusionReason = null,
            targetPresent = null,
            selected = null,
            setSize = result.words,
            errorType = null,
            payload = payload,
        )
        val run = SessionRun(
            exerciseId = ExerciseCatalog.READ_CONTROLLED,
            laboratory = Laboratory.READ,
            difficulty = content.difficulty,
            seed = content.id.hashCode().toLong(),
            plannedTrials = 1,
            completion = SessionCompletion.COMPLETED,
            events = listOf(event),
            durationMicros = readingMillis * 1000L,
            exercisedPauseMicros = 0L,
            supportsSignalDetection = false,
        )
        viewModelScope.launch {
            runCatching { container.sessionRepository.save(run, kind = kind) }
                .onSuccess { state.value = state.value.copy(savedSessionUid = it.sessionUid) }
                .onFailure {
                    state.value = state.value.copy(
                        errorMessage = it.message ?: "The session could not be saved.",
                    )
                }
        }
    }

    class Factory(
        private val container: AppContainer,
        private val contentId: String,
        private val languageTag: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ReadingViewModel(container, contentId, languageTag) as T
    }
}

/** The reading key points as they are stored in the database. */
@kotlinx.serialization.Serializable
internal data class KeyPointJson(
    val id: String = "",
    val ideaEn: String = "",
    val ideaFa: String = "",
    val keywords: List<String> = emptyList(),
)
