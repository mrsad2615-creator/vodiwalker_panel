package io.github.immaghzbad.aetherst.shared.i18n

import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind

/** Shared wording for dashboard and VPN notifications, including the effective Psiphon layer when it is confirmed. */
fun formatLinkNotice(
    notice: LinkNotice,
    strings: AppStrings,
    psiphonLayerActive: Boolean = false,
): String? {
    if (!notice.isCurrent()) return null
    val message = when (notice.kind) {
        LinkNoticeKind.SEARCHING -> strings.LINK_NOTICE_SEARCHING
        LinkNoticeKind.REPLACED -> strings.LINK_NOTICE_REPLACED +
            (notice.detail.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        LinkNoticeKind.BRIDGED -> strings.LINK_NOTICE_BRIDGED
        LinkNoticeKind.NONE_FOUND -> strings.LINK_NOTICE_NONE_FOUND
        LinkNoticeKind.PSIPHON_RETRYING -> strings.LINK_NOTICE_PSIPHON_RETRYING
        LinkNoticeKind.EXIT_LOCAL -> strings.LINK_NOTICE_EXIT_LOCAL
        LinkNoticeKind.NONE -> null
    } ?: return null

    val coreUnderlaySearch = notice.kind == LinkNoticeKind.SEARCHING || notice.kind == LinkNoticeKind.NONE_FOUND
    return if (psiphonLayerActive && coreUnderlaySearch) {
        "$message · ${strings.LINK_NOTICE_PSIPHON_ACTIVE}"
    } else {
        message
    }
}
