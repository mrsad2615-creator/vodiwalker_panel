package com.hadaf.domain.psychometrics.goal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UxInstrumentationTest {

    @Test
    fun everySectionIsMeasuredByAtLeastOneEvent() {
        UxInstrumentation.Section.entries.forEach { section ->
            assertTrue(
                UxInstrumentation.Event.entries.any { it.section == section },
                "no event measures $section"
            )
        }
    }

    @Test
    fun eventNamesAreUniqueAcrossSections() {
        val names = UxInstrumentation.Event.entries.map { it.wireName }
        assertEquals(names.distinct(), names)
    }

    @Test
    fun anEventIsFiledUnderItsOwnSection() {
        assertEquals(
            UxInstrumentation.Section.ARENA,
            UxInstrumentation.sectionOf("session_started")
        )
        assertNull(UxInstrumentation.sectionOf("session_started_typo"))
        assertFalse(UxInstrumentation.isKnown("keystroke_captured"))
    }
}
