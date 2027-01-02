package io.github.immaghzbad.aetherst.shared.model

/** What the app is doing about the link right now, for the VPN notification and the dashboard's status line. */
enum class LinkNoticeKind {
    /** Nothing to say: the link is as it was. */
    NONE,
    /** A scheduled Strong comparison is running after its current-link measurement reported weak quality. */
    SEARCHING,
    /** The search ended on a new link that carries traffic. */
    REPLACED,
    /** No usable direct route is available: the configured Psiphon chain runs without that underlay meanwhile. */
    BRIDGED,
    /** The scheduled comparison found no verified better route; another check follows at the selected interval. */
    NONE_FOUND,
    /** Psiphon was explicitly selected but is not ready yet; the tunnel stays up and Psiphon is retried. */
    PSIPHON_RETRYING,
    /**
     * The link's exit geolocates to the user's own country and no chain leaves elsewhere: the sites that block
     * that country answer with their block page although the tunnel is up (1.18.7 device report: "the site sees
     * me as an attacker" while the exit was in Iran and the Psiphon chain had not come up).
     */
    EXIT_LOCAL,
}

/**
 * The link event the user is told about: the VPN notification and the dashboard's status line show it while it is
 * current — a scheduled-search or bridged notice until the link is confirmed healthy again, the others for two minutes.
 */
data class LinkNotice(
    val kind: LinkNoticeKind,
    /** The edge it concerns ("WireGuard 188.114.96.1:880"), when known. */
    val detail: String = "",
    val at: Long = 0L,
) {
    fun isCurrent(now: Long = System.currentTimeMillis()): Boolean = when (kind) {
        LinkNoticeKind.NONE -> false
        LinkNoticeKind.SEARCHING, LinkNoticeKind.BRIDGED, LinkNoticeKind.PSIPHON_RETRYING, LinkNoticeKind.EXIT_LOCAL -> true
        else -> now - at < 2 * 60_000L
    }
}
