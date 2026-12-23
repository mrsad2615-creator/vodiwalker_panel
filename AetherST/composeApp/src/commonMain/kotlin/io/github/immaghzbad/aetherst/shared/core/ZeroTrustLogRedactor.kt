package io.github.immaghzbad.aetherst.shared.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig

/** Prevent Core diagnostics from echoing configured Zero Trust authentication values into app logs. */
object ZeroTrustLogRedactor {
    private val emailPattern = Regex(
        """\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b""",
        RegexOption.IGNORE_CASE,
    )

    fun redact(line: String, config: AetherConfig): String {
        var safeLine = line
        listOf(config.accessEmail, config.accessId, config.accessSecret, config.accessToken)
            .asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .sortedByDescending { it.length }
            .forEach { credential ->
                safeLine = safeLine.replace(credential, REDACTED, ignoreCase = true)
            }
        return emailPattern.replace(safeLine, REDACTED_EMAIL)
    }

    private const val REDACTED = "[REDACTED]"
    private const val REDACTED_EMAIL = "[REDACTED_EMAIL]"
}
