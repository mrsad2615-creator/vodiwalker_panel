package io.github.immaghzbad.aetherst.shared.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig

/** Prevent Core diagnostics from echoing configured Zero Trust authentication values into app logs. */
object ZeroTrustLogRedactor {
    private val fallbackConfig = AetherConfig()
    private val emailPattern = Regex(
        """\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b""",
        RegexOption.IGNORE_CASE,
    )
    private val urlPattern = Regex("""(?i)\b((?:https?|socks[45]h?)://)[^\s,;\"']+""")
    private val networkFieldPattern = Regex(
        """(?i)\b((?:dns(?:[-_ ]?(?:server|upstream))?|(?:local|remote|server|upstream|proxy|peer|gateway|destination|target|host|domain|ip|address|endpoint|route)(?:[-_ ]?(?:host|ip|address|endpoint|server|domain))?)\s*[:=]\s*)(?:\[[^\]\s]+\]|[^\s,;]+)""",
    )
    private val hostPortPattern = Regex(
        """(?i)(?<![\w./@-])(?:\[[0-9a-f:]+\]|(?:[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?\.)+[a-z0-9-]{2,}|(?:\d{1,3}\.){3}\d{1,3}):\d{1,5}(?![\w.])""",
    )
    private val ipv4Pattern = Regex(
        """(?<![\d.])(?:(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(?:/(?:3[0-2]|[12]?\d))?(?![\d.])""",
    )
    private val ipv6Pattern = Regex(
        """(?i)(?<![0-9a-f:])(?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4}(?:%[a-z0-9_.-]+)?(?:/\d{1,3})?(?![0-9a-f:])""",
    )
    private val hostnamePattern = Regex(
        """(?i)(?<![\w@.-])(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}(?![\w.-])""",
    )

    /** Redacts unconfigured diagnostics (email, URL, endpoint, address, and hostname values) across log sinks. */
    fun redact(line: String): String = redact(line, fallbackConfig)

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
        safeLine = emailPattern.replace(safeLine, REDACTED_EMAIL)
        safeLine = urlPattern.replace(safeLine) { "${it.groupValues[1]}$REDACTED_URL" }
        safeLine = networkFieldPattern.replace(safeLine) { "${it.groupValues[1]}$REDACTED_ENDPOINT" }
        safeLine = hostPortPattern.replace(safeLine, REDACTED_ENDPOINT)
        safeLine = ipv4Pattern.replace(safeLine, REDACTED_IP)
        safeLine = ipv6Pattern.replace(safeLine, REDACTED_IP)
        return hostnamePattern.replace(safeLine, REDACTED_HOST)
    }

    private const val REDACTED = "[REDACTED]"
    private const val REDACTED_EMAIL = "[REDACTED_EMAIL]"
    private const val REDACTED_URL = "[REDACTED_URL]"
    private const val REDACTED_ENDPOINT = "[REDACTED_ENDPOINT]"
    private const val REDACTED_IP = "[REDACTED_IP]"
    private const val REDACTED_HOST = "[REDACTED_HOST]"
}
