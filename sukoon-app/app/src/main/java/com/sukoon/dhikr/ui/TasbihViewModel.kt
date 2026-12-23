package com.sukoon.dhikr.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sukoon.dhikr.core.HapticLevel
import com.sukoon.dhikr.core.Haptics
import com.sukoon.dhikr.core.SoundEngine
import com.sukoon.dhikr.core.SoundStyle
import com.sukoon.dhikr.data.AppContainer
import com.sukoon.dhikr.domain.logic.CounterEngine
import com.sukoon.dhikr.domain.logic.CounterEvent
import com.sukoon.dhikr.domain.model.CounterConfig
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.domain.model.SessionRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class TasbihUiState(
    val dhikr: Dhikr? = null,
    val count: Int = 0,
    val target: Int? = null,
    val roundsPlanned: Int = 1,
    val roundsCompleted: Int = 0,
    val roundProgress: Float = 0f,
    val overallProgress: Float = 0f,
    val isComplete: Boolean = false,
    val canUndo: Boolean = false,
    val pendingCount: Int = 0,
    val startedAtMs: Long = 0L,
    val restoredNotice: Boolean = false,
    val lastEvent: CounterEvent = CounterEvent.None,
    val eventSeq: Long = 0L,
)

/**
 * Drives the flagship tasbih: counting, undo/reset, feedback, session
 * persistence and restart recovery.
 */
class TasbihViewModel(
    private val container: AppContainer,
    private val haptics: Haptics,
    private val sound: SoundEngine,
) : ViewModel() {

    private val engine = CounterEngine()
    private val _state = MutableStateFlow(TasbihUiState())
    val state: StateFlow<TasbihUiState> = _state

    private var sessionStartMs = 0L
    private var pendingCount = 0
    private var hapticLevel: HapticLevel = HapticLevel.LIGHT
    private var soundStyle: SoundStyle = SoundStyle.SOFT

    init {
        viewModelScope.launch {
            container.settingsStore.settings.collect { s ->
                hapticLevel = s.hapticLevel
                soundStyle = s.soundStyle
            }
        }
        viewModelScope.launch {
            container.settingsStore.activeCounter.collect { active ->
                if (active.pendingCount > 0 && _state.value.pendingCount == 0 && _state.value.count == 0) {
                    engine.restore(active.state)
                    sessionStartMs = active.startedAtMs
                    pendingCount = active.pendingCount
                    publish(restored = true, event = CounterEvent.None)
                }
            }
        }
    }

    fun selectDhikr(dhikr: Dhikr) {
        flushSession()
        engine.reset()
        val rec = dhikr.recommendedCount
        engine.configure(CounterConfig(target = rec, roundsPlanned = 1))
        sessionStartMs = System.currentTimeMillis()
        pendingCount = 0
        _state.update { it.copy(dhikr = dhikr, restoredNotice = false) }
        publish(CounterEvent.None)
        persist()
    }

    fun setConfig(target: Int?, roundsPlanned: Int) {
        engine.configure(CounterConfig(target, roundsPlanned))
        publish(CounterEvent.None)
        persist()
    }

    fun increment() {
        val wasComplete = engine.state.isComplete
        val result = engine.increment()
        pendingCount++
        publish(result.event)
        persist()
        when (result.event) {
            is CounterEvent.TargetReached -> {
                haptics.celebrate(hapticLevel)
                sound.play(soundStyle)
                flushSession()
            }
            is CounterEvent.RoundCompleted -> {
                haptics.count(hapticLevel)
                sound.play(soundStyle)
            }
            else -> {
                haptics.count(hapticLevel)
                sound.play(soundStyle)
            }
        }
        if (wasComplete && result.event == CounterEvent.None) {
            // Fresh cycle after completion → new session period.
            sessionStartMs = System.currentTimeMillis()
            pendingCount = 1
            persist()
        }
    }

    fun decrement() {
        val result = engine.decrement()
        if (result.event != CounterEvent.None || engine.state.count >= 0) {
            pendingCount = (pendingCount - 1).coerceAtLeast(0)
            publish(result.event)
            persist()
        }
    }

    fun undo() {
        val result = engine.undo()
        pendingCount = (pendingCount - 1).coerceAtLeast(0)
        publish(result.event)
        persist()
        haptics.count(HapticLevel.LIGHT)
    }

    fun reset() {
        engine.reset()
        pendingCount = 0
        publish(CounterEvent.Reset)
        persist()
    }

    /** Commits the in-progress counting as a history session. */
    fun flushSession() {
        if (pendingCount <= 0) return
        val now = System.currentTimeMillis()
        val dhikrId = _state.value.dhikr?.id ?: return
        val session = SessionRecord(
            id = "sess.${UUID.randomUUID()}",
            dhikrId = dhikrId,
            startedAtMs = sessionStartMs.takeIf { it > 0 } ?: now,
            endedAtMs = now,
            count = pendingCount,
            target = _state.value.target,
            roundsPlanned = _state.value.roundsPlanned,
            roundsCompleted = _state.value.roundsCompleted,
        )
        viewModelScope.launch { container.sessionRepository.save(session) }
        pendingCount = 0
        sessionStartMs = now
        publish(CounterEvent.None)
        viewModelScope.launch { container.settingsStore.clearActiveCounter() }
    }

    private fun persist() {
        val snapshot = engine.snapshot()
        val started = sessionStartMs.takeIf { it > 0 } ?: System.currentTimeMillis()
        viewModelScope.launch {
            container.settingsStore.saveActiveCounter(
                dhikrId = _state.value.dhikr?.id,
                state = snapshot,
                startedAtMs = started,
                pendingCount = pendingCount,
            )
        }
    }

    private fun publish(event: CounterEvent, restored: Boolean = false) {
        val s = engine.state
        _state.update {
            it.copy(
                count = s.count,
                target = s.target,
                roundsPlanned = s.roundsPlanned,
                roundsCompleted = s.roundsCompleted,
                roundProgress = s.roundProgress,
                overallProgress = s.overallProgress,
                isComplete = s.isComplete,
                canUndo = engine.canUndo,
                pendingCount = pendingCount,
                startedAtMs = sessionStartMs,
                restoredNotice = restored || it.restoredNotice,
                lastEvent = event,
                eventSeq = if (event == CounterEvent.None) it.eventSeq else it.eventSeq + 1,
            )
        }
    }

    fun dismissRestoredNotice() = _state.update { it.copy(restoredNotice = false) }

    override fun onCleared() {
        flushSession()
        sound.release()
        super.onCleared()
    }

    companion object {
        fun factory(container: AppContainer, haptics: Haptics, sound: SoundEngine) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    TasbihViewModel(container, haptics, sound) as T
            }
    }
}
