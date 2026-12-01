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

object TimeFormatter {

    const val UNKNOWN_DURATION_TEXT = "--:--"

    fun formatDuration(durationMs: Long?): String {
        if (durationMs == null || durationMs < 0L) return UNKNOWN_DURATION_TEXT
        val clampedSeconds = (durationMs.coerceAtLeast(0L) / 1_000L)
        val hours = clampedSeconds / 3_600L
        val minutes = (clampedSeconds % 3_600L) / 60L
        val seconds = clampedSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatRemaining(remainingMs: Long?): String {
        if (remainingMs == null || remainingMs < 0L) return UNKNOWN_DURATION_TEXT
        val safe = remainingMs.coerceAtLeast(0L)
        return "-" + formatDuration(safe)
    }

    fun formatStopwatch(elapsedMs: Long, includeTenths: Boolean = false): String {
        val safe = elapsedMs.coerceAtLeast(0L)
        val base = formatDuration(safe)
        if (!includeTenths) return base
        val tenths = (safe % 1_000L) / 100L
        return String.format(Locale.US, "%s.%d", base, tenths)
    }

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
