package ir.hadaf.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ir.hadaf.core.time.WallClock
import ir.hadaf.di.AppContainer
import ir.hadaf.domain.metrics.TypingPayloadParser
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.domain.model.SessionCompletion
import ir.hadaf.domain.model.SessionKind
import ir.hadaf.exercise.runtime.SessionRun
import ir.hadaf.exercise.runtime.TrialEventRecord
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.labs.type.TypingAnalyzer
import ir.hadaf.labs.type.TypingLanguage
import ir.hadaf.labs.type.TypingResult
import ir.hadaf.labs.type.TypingSession
import ir.hadaf.labs.type.TypingTexts
import ir.hadaf.science.ExerciseCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** The typing screen state. */
data class TypingUiState(
    val language: TypingLanguage = TypingLanguage.PERSIAN,
    val textId: String = "fa-01",
    val target: String = "",
    val title: String = "",
    val typed: String = "",
    val started: Boolean = false,
    val finished: Boolean = false,
    val result: TypingResult? = null,
    val savedSessionUid: String? = null,
    val errorMessage: String? = null,
    val keystrokes: Int = 0,
)

/**
 * Drives the TYPE laboratory.
 *
 * Typing is not a trial sequence, so it does not use [TrialRunner]. It still produces a
 * [SessionRun]: one synthetic event carries the compact typing payload, and the same
 * [ir.hadaf.domain.metrics.SessionMetricsCalculator] that serves the other laboratories reads it
 * back. That is the reason a typing session appears in analytics exactly like any other session.
 *
 * The timer starts at the first keystroke. Reading the text before starting is free, which is what
 * makes the measured speed a typing speed and not a reading-plus-typing speed.
 */
class TypingViewModel(
    private val container: AppContainer,
    initialLanguage: TypingLanguage = TypingLanguage.PERSIAN,
    initialTextId: String? = null,
    private val kind: SessionKind = SessionKind.TRAINING,
) : ViewModel() {

    private var session: TypingSession? = null
    private val state = MutableStateFlow(TypingUiState(language = initialLanguage))
    val uiState: StateFlow<TypingUiState> = state.asStateFlow()

    init {
        load(initialLanguage, initialTextId)
    }

    fun load(language: TypingLanguage, textId: String? = null) {
        val pool = TypingTexts.forLanguage(language)
        val text = textId?.let { TypingTexts.byId(it) }?.takeIf { it.language == language }
            ?: pool.first()
        session = TypingSession(target = text.body, language = language)
        state.value = TypingUiState(
            language = language,
            textId = text.id,
            target = text.body,
            title = if (language == TypingLanguage.PERSIAN) text.titleFa else text.titleEn,
        )
    }

    fun onTextChanged(newText: String) {
        val session = session ?: return
        val nowMicros = container.clock.nowNanos() / 1_000L
        val previous = state.value.typed
        if (!state.value.started) {
            // The first real character starts the timer, not the focus event.
            if (newText.isEmpty()) return
        }
        if (newText.length > previous.length) {
            val added = newText.substring(previous.length)
            added.forEachIndexed { offset, char ->
                session.record(char = char, nowMicros = nowMicros + offset.toLong())
            }
        } else if (newText.length < previous.length) {
            repeat(previous.length - newText.length) {
                session.record(char = null, nowMicros = nowMicros, isDeletion = true)
            }
        }
        state.value = state.value.copy(
            typed = newText,
            started = session.started,
            keystrokes = session.keystrokeCount,
        )
    }

    /** Scores the text and saves the session. Called by the Finish button, not automatically. */
    fun finish() {
        val session = session ?: return
        if (state.value.finished) return
        val nowMicros = container.clock.nowNanos() / 1_000L
        val submission = session.submission(typedText = state.value.typed, nowMicros = nowMicros)
        val result = TypingAnalyzer.analyze(state.value.target, submission)
        state.value = state.value.copy(finished = true, result = result)

        val payload = TypingPayloadParser.encode(
            typedCharacters = result.typedCharacters,
            correctCharacters = result.correctCharacters,
            incorrectCharacters = result.incorrectCharacters,
            uncorrectedErrors = result.uncorrectedErrors,
            correctedErrors = result.correctedErrors,
            grossWpm = result.grossWpm,
            netWpm = result.netWpm,
            charactersPerMinute = result.charactersPerMinute,
            accuracyPercent = result.accuracyPercent,
            rhythmConsistencyPercent = result.rhythmConsistencyPercent,
        )

        val event = TrialEventRecord(
            trialIndex = 0,
            condition = "typing",
            difficulty = 1,
            stimulusMicros = 0L,
            responseMicros = submission.effectiveMicros.coerceAtLeast(1L),
            outcome = if (result.accuracyPercent >= 99.0) TrialOutcome.CORRECT else TrialOutcome.INCORRECT,
            valid = true,
            exclusionReason = null,
            targetPresent = null,
            selected = null,
            setSize = result.targetCharsOrNull(),
            errorType = null,
            payload = payload,
        )

        val run = SessionRun(
            exerciseId = ExerciseCatalog.TYPE_TIMED,
            laboratory = Laboratory.TYPE,
            difficulty = 1,
            seed = UUID.randomUUID().mostSignificantBits,
            plannedTrials = result.targetCharacters,
            completion = if (result.isComplete) SessionCompletion.COMPLETED else SessionCompletion.ABANDONED,
            events = listOf(event),
            durationMicros = submission.effectiveMicros,
            exercisedPauseMicros = submission.pausesMicros,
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

    fun restart() = load(state.value.language, state.value.textId)

    private fun TypingResult.targetCharsOrNull(): Int? = targetCharacters

    class Factory(
        private val container: AppContainer,
        private val language: TypingLanguage = TypingLanguage.PERSIAN,
        private val textId: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TypingViewModel(container, language, textId) as T
    }
}
