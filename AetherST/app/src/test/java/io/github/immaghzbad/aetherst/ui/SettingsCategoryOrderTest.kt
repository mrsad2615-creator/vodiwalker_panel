package io.github.immaghzbad.aetherst.ui

import io.github.immaghzbad.aetherst.shared.ui.screens.SettingsPage
import io.github.immaghzbad.aetherst.shared.ui.screens.settingsCategoryOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsCategoryOrderTest {
    @Test
    fun settingsPutEverydayConfigurationBeforeSpecializedAndMaintenancePages() {
        assertEquals(
            listOf(
                SettingsPage.PRESETS,
                SettingsPage.CONNECTION,
                SettingsPage.PROTOCOL,
                SettingsPage.NETWORK,
                SettingsPage.SECURITY,
                SettingsPage.ZEROTRUST,
                SettingsPage.DIAGNOSTICS,
                SettingsPage.HEV_ENGINE,
                SettingsPage.INTERFACE,
                SettingsPage.SYSTEM,
            ),
            settingsCategoryOrder(isAndroid = true, zeroTrustActive = true),
        )
    }

    @Test
    fun platformAndProtocolSpecificPagesRemainConditionallyVisible() {
        assertEquals(
            listOf(
                SettingsPage.PRESETS,
                SettingsPage.CONNECTION,
                SettingsPage.PROTOCOL,
                SettingsPage.NETWORK,
                SettingsPage.SECURITY,
                SettingsPage.DIAGNOSTICS,
                SettingsPage.INTERFACE,
                SettingsPage.SYSTEM,
            ),
            settingsCategoryOrder(isAndroid = false, zeroTrustActive = false),
        )
    }
}
