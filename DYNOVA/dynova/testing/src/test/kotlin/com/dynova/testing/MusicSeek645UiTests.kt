package com.dynova.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.*
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class MusicSeek645UiTests {
    @get:Rule val rule = createComposeRule()
    @Test fun longPressSeeksSimulationAndIsUnavailableWithoutCapabilityInBothModes() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        var disableSeek by mutableStateOf(false)
        rule.setContent {
            val s by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            val music = p.primaryActivity as? IslandActivity.Music
            val shown = if (disableSeek && music != null) p.copy(primaryActivity = music.copy(capabilities = music.capabilities.copy(canSeek = false))) else p
            DynovaTheme(settings = s) {
                Box(Modifier.width(360.dp).height(600.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(shown, s, c, c.artworkCache, QuickActionState(), true, 360.dp, isInlinePreview = true)
                }
            }
        }
        for (mode in listOf(false, true)) {
            rule.runOnIdle {
                disableSeek = false
                h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = mode))
                c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.LARGE)
            }
            rule.mainClock.advanceTimeBy(1000)
            rule.waitForIdle()
            val before = (c.presentation.value.primaryActivity as IslandActivity.Music).basePositionMs
            rule.onNodeWithContentDescription("Next track").performSemanticsAction(SemanticsActions.OnLongClick)
            rule.waitForIdle()
            val after = (c.presentation.value.primaryActivity as IslandActivity.Music).basePositionMs
            assertEquals(before + 10_000L, after)
            rule.runOnIdle { disableSeek = true }
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Next track").assert(!SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
            rule.onNodeWithContentDescription("Previous track").assert(!SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        }
    }
    @Test fun expandedSurfaceSwitchActuallyChangesRenderedPixelsInBothModes() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        var view: android.view.View? = null
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            val s by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            DynovaTheme(settings = s) {
                Box(Modifier.width(360.dp).height(500.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(p, s, c, c.artworkCache, QuickActionState(), true, 360.dp, isInlinePreview = true)
                }
            }
        }
        fun capture(): android.graphics.Bitmap {
            val v = requireNotNull(view)
            val bitmap = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bitmap))
            return bitmap
        }
        for (mode in listOf(false, true)) {
            rule.runOnIdle {
                h.settingsFlow.value = h.settingsFlow.value.copy(batterySaverMode = true, activityColorsEnabled = false,
                    titanium = h.settingsFlow.value.titanium.copy(enabled = mode, colorfulEffects = false))
                c.previewTestScenario(TestScenario.CHARGING, IslandVisualSize.LARGE)
            }
            rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
            lateinit var neutral: android.graphics.Bitmap
            rule.runOnIdle { neutral = capture() }
            rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(activityColorsEnabled = true) }
            rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
            lateinit var coloured: android.graphics.Bitmap
            rule.runOnIdle { coloured = capture() }
            var changed = 0
            for (y in 0 until neutral.height step 4) for (x in 0 until neutral.width step 4) {
                if (neutral.getPixel(x, y) != coloured.getPixel(x, y)) changed++
            }
            assertTrue("colour must affect visible pixels in mode=$mode, changed=$changed", changed > 100)
        }
    }

}
