package io.github.immaghzbad.aetherst.core

/**
 * Port-only lifetime policy for UDP associations.
 *
 * A port number cannot identify negotiated RTP/RTCP media reliably: modern VoIP commonly uses ephemeral ports,
 * and unrelated applications use the same range. Keep the extended grace period limited to well-known SIP,
 * STUN/TURN and secure TURN service ports. Unrecognized ports, including ephemeral media ports, use the normal
 * timeout; active flows refresh their own activity timestamp as packets arrive.
 */
internal object UdpFlowIdlePolicy {
    const val DEFAULT_IDLE_TIMEOUT_MS = 60_000L
    const val REALTIME_SERVICE_IDLE_TIMEOUT_MS = 180_000L

    private val realtimeServicePorts = setOf(
        3478, // STUN / TURN
        5060, // SIP over UDP
        5349, // TURN over TLS/DTLS
    )

    fun idleTimeoutMs(destinationPort: Int): Long =
        if (destinationPort in realtimeServicePorts) REALTIME_SERVICE_IDLE_TIMEOUT_MS else DEFAULT_IDLE_TIMEOUT_MS
}
