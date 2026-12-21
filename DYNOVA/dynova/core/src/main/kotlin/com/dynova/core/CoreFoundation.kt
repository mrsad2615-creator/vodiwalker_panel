package com.dynova.core

import android.os.SystemClock
import com.dynova.domain.model.DiagnosticEvent
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.ServiceHealthSnapshot
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.DiagnosticsLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class SystemClockProvider : ClockProvider {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    override fun currentTimeMillis(): Long = System.currentTimeMillis()
    override fun currentEpochDay(): Long = runCatching { LocalDate.now().toEpochDay() }
        .getOrDefault(System.currentTimeMillis() / 86_400_000L)
}

class InMemoryDiagnosticsLogger(
    private val clock: ClockProvider,
    private val maxEntries: Int = 120
) : DiagnosticsLogger {

    private val nextId = AtomicLong(1L)
    private val _events = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    override val events: StateFlow<List<DiagnosticEvent>> = _events.asStateFlow()

    private val _health = MutableStateFlow(ServiceHealthSnapshot())
    override val health: StateFlow<ServiceHealthSnapshot> = _health.asStateFlow()

    override fun log(
        subsystem: String,
        severity: DiagnosticSeverity,
        messageEn: String,
        messageFa: String
    ) {
        val entry = DiagnosticEvent(
            id = nextId.getAndIncrement(),
            timestampMs = clock.currentTimeMillis(),
            subsystem = subsystem,
            severity = severity,
            messageEn = messageEn,
            messageFa = messageFa
        )
        _events.update { current ->
            (listOf(entry) + current).take(maxEntries)
        }
    }

    override fun updateHealth(transform: (ServiceHealthSnapshot) -> ServiceHealthSnapshot) {
        _health.update(transform)
    }

    override fun clearEvents() {
        _events.value = emptyList()
    }
}

/**
 * Every time string the island shows.
 *
 * The formatting rules moved to [com.dynova.domain.engine.TimeText] when they were tested:
 * two of them were wrong and neither was observable from here. What stays behind is the
 * Android-shaped surface the rest of the app already calls, delegating one-to-one, plus the
 * wall-clock helpers that genuinely need a Calendar.
 */
object TimeFormatter {

    const val UNKNOWN_DURATION_TEXT = com.dynova.domain.engine.TimeText.UNKNOWN

    fun formatDuration(durationMs: Long?): String =
        com.dynova.domain.engine.TimeText.duration(durationMs)

    /**
     * The remaining time, with a minus only when there is something left.
     *
     * `formatRemaining(0)` used to return `-00:00` — a minus sign with nothing to modify,
     * which cost two characters of a 40 dp pill to say nothing at all.
     */
    fun formatRemaining(remainingMs: Long?): String =
        com.dynova.domain.engine.TimeText.remaining(remainingMs)

    fun formatStopwatch(elapsedMs: Long, includeTenths: Boolean = false): String =
        com.dynova.domain.engine.TimeText.stopwatch(elapsedMs, includeTenths)

    fun formatClockTimestamp(epochMs: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }
        return String.format(
            Locale.US,
            "%02d:%02d:%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE),
            cal.get(java.util.Calendar.SECOND)
        )
    }

    fun formatHourMinute(epochMs: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }
        return String.format(
            Locale.US,
            "%02d:%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE)
        )
    }
}
