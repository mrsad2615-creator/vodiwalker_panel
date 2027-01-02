package io.github.immaghzbad.aetherst.ui

import io.github.immaghzbad.aetherst.shared.ui.screens.settingsSearchMatches
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    @Test
    fun searchTrimsWhitespaceAndIgnoresLatinCase() {
        assertTrue(settingsSearchMatches("  DNS ", listOf("Network parameters", "dns")))
    }

    @Test
    fun searchSupportsPersianTerms() {
        assertTrue(settingsSearchMatches("پراکسی", listOf("شبکه", "پراکسی و پورت")))
    }

    @Test
    fun blankSearchLeavesAllEntriesVisible() {
        assertTrue(settingsSearchMatches("  ", listOf("Connection", "Network")))
    }

    @Test
    fun unmatchedSearchDoesNotShowAnEntry() {
        assertFalse(settingsSearchMatches("fonts", listOf("Network", "DNS")))
    }
}
