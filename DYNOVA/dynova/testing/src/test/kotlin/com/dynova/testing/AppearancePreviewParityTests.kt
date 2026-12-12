package com.dynova.testing

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.presentation.DynovaAppRoot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class AppearancePreviewParityTests {
    @get:Rule val rule = createComposeRule()

    @Test fun allFourPreviewThemesRemainSelectableAndUpdateSettings() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.onNodeWithTag("navigation_SETTINGS").performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        rule.onNodeWithText("ظاهر و زبان").performScrollTo().performClick()
        rule.waitForIdle()
        for ((label, expected) in listOf(
            "NOIR GLASS" to DynovaThemeMode.NOIR_GLASS,
            "OBSIDIAN CHROME" to DynovaThemeMode.OBSIDIAN_CHROME,
            "CRYSTAL WHITE" to DynovaThemeMode.CRYSTAL_WHITE,
            "PRISMATIC MONO" to DynovaThemeMode.PRISMATIC_MONO
        )) {
            rule.onNodeWithText(label).performScrollTo().performClick()
            rule.waitForIdle()
            assertEquals(expected, h.settingsFlow.value.themeMode)
        }
    }
}
