package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.core.ZeroTrustLogRedactor
import io.github.immaghzbad.aetherst.shared.model.LogEntry
import io.github.immaghzbad.aetherst.shared.model.LogLevel
import io.github.immaghzbad.aetherst.platform.Settings
import io.github.immaghzbad.aetherst.platform.getCurrentTimestamp
import io.github.immaghzbad.aetherst.shared.model.AetherLogLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object LogRepository {
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    /**
     * The newest warning or error line — what the dashboard shows as the reason. Its own flow, so the dashboard
     * recomposes when there is a new reason and not on every one of the dozens of lines a connect writes.
     */
    private val _lastProblem = MutableStateFlow<LogEntry?>(null)
    val lastProblem: StateFlow<LogEntry?> = _lastProblem.asStateFlow()

    @Volatile
    var currentAppLogLevel: AetherLogLevel = AetherLogLevel.INFO
    @Volatile
    var currentCoreLogLevel: AetherLogLevel = AetherLogLevel.INFO

    private var settings: Settings? = null
    private var logIdCounter = 1L
    var fileLogWriter: ((LogLevel, String, String) -> Unit)? = null

    private val sensitivePatterns = listOf(
        "access_token", "access_secret", "access_id", "access_client_id", "access_client_secret", "access_email",
        "refresh_token", "id_token", "token", "secret", "password", "passwd", "api_key", "api-key",
        "upstream_proxy", "AETHER_UPSTREAM", "cert_pem", "key_pem", "private_key", "wg_private_key",
        "wg_peer_public_key", "client_id",
    )
    /** One compiled pattern per secret name: the list is fixed, and a regex was built on every redaction. */
    private val sensitiveRegexes: List<Pair<String, Regex>> = sensitivePatterns.map { it to Regex("$it[:\\s=]+[^\\s,;]+", RegexOption.IGNORE_CASE) }
    /** Redact an auth scheme and its credential together; treating only `Authorization` as a value leaks the token. */
    private val authorizationHeaderRegex = Regex(
        """(?i)\b((?:proxy-)?authorization)[:\s=]+(?:"(?:bearer|basic)\s+[^\"]*"|'(?:bearer|basic)\s+[^']*'|(?:bearer|basic)\s+[^\s,;]+|"[^\"]*"|'[^']*'|[^\s,;]+)""",
    )
    private val bearerCredentialRegex = Regex("""(?i)\bBearer\s+("[^\"]*"|'[^']*'|[^\s,;]+)""")
    /** Proxy URLs are sometimes logged without a credential label; never persist their URI userinfo. */
    private val uriUserInfoRegex = Regex("""(?i)\b([a-z][a-z0-9+.-]*://)[^/\s@]+@""")
    /** Catch embedded credentials in URLs without requiring a scheme. */
    private val authorityUserInfoRegex = Regex("""(?i)\b([a-z][a-z0-9+.-]*://)?[^/\s:@]+:[^/\s@]+@(?=[^/\s]+)""")

    fun initialize(settings: Settings) {
        if (this.settings != null) return
        this.settings = settings

        val savedLogsJson = settings.getString("saved_logs", "")
        if (savedLogsJson.isNotEmpty()) {
            try {
                val decodedLogs = Json.decodeFromString<List<LogEntry>>(savedLogsJson)
                val loadedLogs = decodedLogs.map { entry -> entry.copy(message = sanitize(entry.message)) }
                _logs.value = loadedLogs
                logIdCounter = (loadedLogs.maxOfOrNull { it.id } ?: 0) + 1
                _lastProblem.value = loadedLogs.lastOrNull { it.level == LogLevel.WARN || it.level == LogLevel.ERROR }
                if (loadedLogs != decodedLogs) saveLogs(loadedLogs)
            } catch (_: Exception) {}
        }
    }

    fun log(level: LogLevel, message: String, tag: String = "AetherSystem") {
        val sanitizedMessage = sanitize(message)
        runCatching { fileLogWriter?.invoke(level, tag, sanitizedMessage) }

        val isCore = tag == "AetherCore" || tag == "AetherRegistration"
        val configLevel = if (isCore) currentCoreLogLevel else currentAppLogLevel

        val shouldLog = when (configLevel) {
            AetherLogLevel.OFF -> false
            AetherLogLevel.ERROR -> level == LogLevel.ERROR
            AetherLogLevel.WARN -> level == LogLevel.WARN || level == LogLevel.ERROR
            AetherLogLevel.INFO -> level == LogLevel.INFO || level == LogLevel.WARN || level == LogLevel.ERROR
            AetherLogLevel.DEBUG -> true
        }

        if (!shouldLog) return

        val timestamp = getCurrentTimestamp()

        val entry = LogEntry(
            id = logIdCounter++,
            timestamp = timestamp,
            level = level,
            tag = tag,
            message = sanitizedMessage
        )

        synchronized(this) {
            val current = _logs.value.toMutableList()
            if (current.size >= MAX_ENTRIES) {
                current.removeAt(0)
            }
            current.add(entry)
            _logs.value = current
            saveLogs(current)
        }
        if (level == LogLevel.WARN || level == LogLevel.ERROR) _lastProblem.value = entry
    }

    private const val MAX_ENTRIES = 1000

    private fun sanitize(input: String): String {
        var output = authorizationHeaderRegex.replace(input) { match ->
            "${match.groupValues[1]}: [REDACTED]"
        }
        output = bearerCredentialRegex.replace(output, "Bearer [REDACTED]")
        for ((pattern, regex) in sensitiveRegexes) {
            if (output.contains(pattern, ignoreCase = true)) {
                output = regex.replace(output, "$pattern: [REDACTED]")
            }
        }
        output = uriUserInfoRegex.replace(output) { match ->
            "${match.groupValues[1]}[REDACTED]@"
        }
        output = authorityUserInfoRegex.replace(output) { match ->
            "${match.groupValues[1]}[REDACTED]@"
        }
        return ZeroTrustLogRedactor.redact(output)
    }

    /** Apply the same credential and endpoint rules to diagnostic files outside the persisted log stream. */
    fun sanitizeForLog(input: String): String = sanitize(input)

    /**
     * Persistence is debounced: a connect produces dozens of lines a second, and writing a thousand entries as
     * JSON on every line used to cost more than the tunnel work itself. One write after a quiet spell of 1.5 s,
     * never postponed by more than ~10 s during a long burst.
     */
    private val saveSignal = Channel<Unit>(Channel.CONFLATED)
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
        // Nothing else to do: the next save writes the whole list again.
    })
    init {
        saveScope.launch {
            while (true) {
                saveSignal.receive()
                var waited = 0L
                while (waited < MAX_SAVE_DELAY_MS) {
                    delay(SAVE_QUIET_MS)
                    waited += SAVE_QUIET_MS
                    if (!saveSignal.tryReceive().isSuccess) break
                }
                writeLogsNow()
            }
        }
    }

    private fun saveLogs(list: List<LogEntry>) {
        saveSignal.trySend(Unit)
    }

    /** Writes the current list right away and waits for the disk (the crash handler cannot wait for the debounce). */
    fun flushSync() {
        writeLogsNow()
        settings?.flush()
    }

    private fun writeLogsNow() {
        try {
            val json = Json.encodeToString(_logs.value)
            settings?.putString("saved_logs", json)
        } catch (_: Exception) {}
    }

    private const val SAVE_QUIET_MS = 1_500L
    private const val MAX_SAVE_DELAY_MS = 10_000L

    fun i(message: String, tag: String = "AetherSystem") = log(LogLevel.INFO, message, tag)
    fun w(message: String, tag: String = "AetherSystem") = log(LogLevel.WARN, message, tag)
    fun e(message: String, tag: String = "AetherSystem") = log(LogLevel.ERROR, message, tag)
    fun d(message: String, tag: String = "AetherSystem") = log(LogLevel.DEBUG, message, tag)

    fun clear() {
        synchronized(this) {
            _logs.value = emptyList()
            _lastProblem.value = null
            writeLogsNow()
        }
    }
}
