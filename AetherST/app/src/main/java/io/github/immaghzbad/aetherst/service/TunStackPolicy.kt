package io.github.immaghzbad.aetherst.service

/** One VpnService address configuration to try while establishing the tunnel interface. */
internal data class TunStackCandidate(
    val ipv6: String?,
    val ipv6Prefix: Int,
    val label: String,
)

/** Keeps dual-stack fallbacks ahead of IPv4-only and never silently weakens enabled IPv6 leak protection. */
internal object TunStackPolicy {
    val candidates = listOf(
        TunStackCandidate(ipv6 = "fd00::1", ipv6Prefix = 120, label = "dual-stack"),
        TunStackCandidate(ipv6 = "fd42:5348::1", ipv6Prefix = 64, label = "dual-stack-alt"),
        TunStackCandidate(ipv6 = null, ipv6Prefix = 0, label = "ipv4-only"),
    )

    fun mayEstablish(candidate: TunStackCandidate, ipv6LeakProtection: Boolean): Boolean =
        !ipv6LeakProtection || candidate.ipv6 != null
}
