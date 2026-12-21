package com.dynova.testing

import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dynova.domain.engine.MusicEqualizer
import com.dynova.domain.model.AppLanguage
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
class MusicAudioMasterUiTests {
    @get:Rule val rule = createComposeRule()

    @Test fun presetIsReachableAndUpdatesRealSettings() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.onNodeWithTag("navigation_SETTINGS").performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("settings_look_sound")
        rule.onNodeWithText("موسیقی").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("music_audio_master")
        rule.onNodeWithText("باس").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(MusicEqualizer.presetGains(MusicEqualizer.Preset.BASS_BOOST), h.settingsFlow.value.musicEqGains)
        rule.onNodeWithText("انتخاب فایل WAV").assertExists()
        rule.onNodeWithText("ذخیرهٔ فایل پردازش‌شده").assertExists()
    }
}
