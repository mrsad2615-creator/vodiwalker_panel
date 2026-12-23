package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.i18n.StringsEn
import io.github.immaghzbad.aetherst.shared.i18n.formatLinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class LinkNoticeTextTest {
    @Test
    fun searchingNoticeSeparatesCoreUnderlayFromConfirmedPsiphonPath() {
        val notice = LinkNotice(LinkNoticeKind.SEARCHING, at = System.currentTimeMillis())

        val text = formatLinkNotice(notice, StringsEn, psiphonLayerActive = true)

        assertEquals(
            "${StringsEn.LINK_NOTICE_SEARCHING} · ${StringsEn.LINK_NOTICE_PSIPHON_ACTIVE}",
            text,
        )
    }

    @Test
    fun noRouteNoticeDoesNotClaimPsiphonWhenItsPathIsNotConfirmed() {
        val notice = LinkNotice(LinkNoticeKind.NONE_FOUND, at = System.currentTimeMillis())

        val text = formatLinkNotice(notice, StringsEn, psiphonLayerActive = false)

        assertNotNull(text)
        assertFalse(text!!.contains(StringsEn.LINK_NOTICE_PSIPHON_ACTIVE))
    }

    @Test
    fun bridgedNoticeAlreadyDescribesThePsiphonPathAndIsNotDuplicated() {
        val notice = LinkNotice(LinkNoticeKind.BRIDGED, at = System.currentTimeMillis())

        val text = formatLinkNotice(notice, StringsEn, psiphonLayerActive = true)

        assertEquals(StringsEn.LINK_NOTICE_BRIDGED, text)
    }
}
