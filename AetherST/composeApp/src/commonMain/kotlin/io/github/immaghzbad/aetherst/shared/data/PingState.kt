package io.github.immaghzbad.aetherst.shared.data

import kotlinx.serialization.Serializable

@Serializable
data class PingState(
    val tcpConnectMs: Long = -1,
    val httpResponseMs: Long = -1,
    val isPinging: Boolean = false,
    val error: String? = null,
) {
    /** Prefer the transport-level connect measurement; use HTTP only when that probe had no result. */
    val displayLatencyMs: Long
        get() = tcpConnectMs.takeIf { it >= 0 } ?: httpResponseMs

    val displayMetric: String
        get() = when {
            tcpConnectMs >= 0 -> "TCP"
            httpResponseMs >= 0 -> "HTTP"
            else -> ""
        }
}
