package io.github.immaghzbad.aetherst.shared.model

/** What the app is doing about the link right now, for the VPN notification and the dashboard's status line. */
enum class LinkNoticeKind {
    /** Nothing to say: the link is as it was. */
    NONE,
    /** The link faded or died: a measured replacement is being searched (the edge in use was set aside). */
    SEARCHING,
    /** The search ended on a new link that carries traffic. */
    REPLACED,
    /** The direct link is dead and nothing direct answered: Psiphon runs without the upstream meanwhile. */
    BRIDGED,
    /** The search found no link that carries traffic; the next one follows. */
    NONE_FOUND,
}

/**
 * The link event the user is told about: the VPN notification and the dashboard's status line show it while it is
 * current — a searching or bridged notice until the link answers again, the others for two minutes.
 */
data class LinkNotice(
    val kind: LinkNoticeKind,
    /** The edge it concerns ("WireGuard 188.114.96.1:880"), when known. */
    val detail: String = "",
    val at: Long = 0L,
) {
    fun isCurrent(now: Long = System.currentTimeMillis()): Boolean = when (kind) {
        LinkNoticeKind.NONE -> false
        LinkNoticeKind.SEARCHING, LinkNoticeKind.BRIDGED -> true
        else -> now - at < 2 * 60_000L
    }
}
