package com.dynova.testing

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.QuickActionState
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
open class DynovaMotionRegressionTests {
    @get:Rule val composeRule = createComposeRule()

    private fun runMorph(language: AppLanguage, scenario: TestScenario = TestScenario.MUSIC) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(language, true)
        val coord = harness.deps.coordinator
        val compactWindowWidth = if (scenario == TestScenario.MULTI_ISLAND) 336.dp else 228.dp
        var windowWidth by mutableStateOf(compactWindowWidth)
        composeRule.setContent {
            val s by harness.settingsFlow.collectAsState()
            val pres by coord.presentation.collectAsState()
            DynovaTheme(settings = s) {
                Box(Modifier.width(388.dp).height(320.dp), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.width(windowWidth).height(296.dp), contentAlignment = Alignment.TopCenter) {
                        DynovaIslandCapsule(pres, s, coord, coord.artworkCache, QuickActionState(), true, 388.dp)
                    }
                }
            }
        }
        composeRule.runOnIdle { coord.startTestScenario(scenario) }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        fun center() = composeRule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x
        val anchor = center()
        val errors = mutableListOf<Float>()
        composeRule.runOnIdle { windowWidth = 365.dp; coord.setDisplayState(IslandDisplayState.EXPANDED) }
        repeat(36) { composeRule.mainClock.advanceTimeBy(16); errors.add(abs(center() - anchor)) }
        composeRule.runOnIdle { coord.setDisplayState(IslandDisplayState.COMPACT) }
        // WindowManager releases the expanded canvas at roughly 390 ms, not after the
        // spring necessarily finishes; exercise the real width change mid-settle.
        repeat(24) { composeRule.mainClock.advanceTimeBy(16); errors.add(abs(center() - anchor)) }
        composeRule.runOnIdle { windowWidth = compactWindowWidth }
        repeat(12) { composeRule.mainClock.advanceTimeBy(16); errors.add(abs(center() - anchor)) }
        composeRule.mainClock.autoAdvance = true
        assertTrue("$language shell drift: maximum ${errors.maxOrNull()} pixels; frames=$errors", errors.all { it <= 3f })
    }
    @Test fun directPanelOpensAndClosesKeepingCenter() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        composeRule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            DynovaTheme(settings = settings) {
                Box(Modifier.width(388.dp).height(320.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(presentation, settings, c, c.artworkCache, QuickActionState(), true, 388.dp)
                }
            }
        }
        composeRule.runOnIdle { c.startTestScenario(TestScenario.MUSIC) }
        composeRule.mainClock.autoAdvance = false
        fun bounds() = composeRule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        composeRule.mainClock.advanceTimeBy(1000)
        val summary = bounds()
        composeRule.runOnIdle { c.onShortTap() }
        composeRule.mainClock.advanceTimeBy(1300)
        val panel = bounds()
        composeRule.runOnIdle { c.onShortTap() }
        composeRule.mainClock.advanceTimeBy(1300)
        val closed = bounds()
        assertTrue("panel must expand beyond summary", summary.width < panel.width && summary.height < panel.height)
        assertTrue("closed returns to summary width", abs(closed.width - summary.width) <= 3f)
        assertTrue("opening anchor drift", abs(summary.center.x - panel.center.x) <= 3f)
        assertTrue("closing anchor drift", abs(closed.center.x - panel.center.x) <= 3f)
        composeRule.mainClock.autoAdvance = true
        c.stopTestMode()
    }
    @Test fun interruptionReturnsToSummaryWithoutCenterJump() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        composeRule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            DynovaTheme(settings = settings) {
                Box(Modifier.width(388.dp).height(320.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(presentation, settings, c, c.artworkCache, QuickActionState(), true, 388.dp)
                }
            }
        }
        composeRule.runOnIdle { c.startTestScenario(TestScenario.MUSIC) }
        composeRule.mainClock.autoAdvance = false
        fun bounds() = composeRule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        composeRule.mainClock.advanceTimeBy(1200)
        val summary = bounds()
        composeRule.runOnIdle { c.onShortTap() }
        composeRule.mainClock.advanceTimeBy(80)
        val before = bounds()
        composeRule.runOnIdle { c.onShortTap() }
        composeRule.mainClock.advanceTimeBy(16)
        val after = bounds()
        assertTrue("interruption must not jump in width", abs(before.width - after.width) < 100f)
        assertTrue("interruption must keep camera anchor", abs(before.center.x - after.center.x) <= 3f)
        composeRule.mainClock.advanceTimeBy(1200)
        val closed = bounds()
        assertTrue("reversal must settle closed: summary=${summary.width}, closed=${closed.width}", abs(summary.width - closed.width) <= 3f)
        composeRule.mainClock.autoAdvance = true
        c.stopTestMode()
    }

    @Test fun musicAndVolumeActuallyUseDifferentOpeningTrajectories() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        composeRule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            DynovaTheme(settings = settings) {
                Box(Modifier.width(388.dp).height(320.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(presentation, settings, c, c.artworkCache, QuickActionState(), true, 388.dp)
                }
            }
        }
        composeRule.mainClock.autoAdvance = false
        fun width() = composeRule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width
        fun progress(scenario: TestScenario): Float {
            composeRule.runOnIdle { c.previewTestScenario(scenario, com.dynova.domain.model.IslandVisualSize.SMALL) }
            composeRule.mainClock.advanceTimeBy(1200)
            val from = width()
            composeRule.runOnIdle { c.onShortTap() }
            composeRule.mainClock.advanceTimeBy(100)
            val early = width()
            composeRule.mainClock.advanceTimeBy(1200)
            val to = width()
            return (early - from) / (to - from)
        }
        val music = progress(TestScenario.MUSIC)
        val volume = progress(TestScenario.VOLUME_HUD)
        assertTrue("volume should resolve faster than music: music=$music volume=$volume", volume > music + 0.03f)
        composeRule.mainClock.autoAdvance = true
        c.stopTestMode()
    }

    @Test fun reducedMotionSnapsPanelButRetainsActivityContent() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        h.settingsFlow.value = h.settingsFlow.value.copy(batterySaverMode = true)
        composeRule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            DynovaTheme(settings = settings) {
                Box(Modifier.width(388.dp).height(320.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(presentation, settings, c, c.artworkCache, QuickActionState(), true, 388.dp)
                }
            }
        }
        composeRule.runOnIdle { c.startTestScenario(TestScenario.MUSIC) }
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle { c.onShortTap() }
        composeRule.mainClock.advanceTimeBy(80)
        fun width() = composeRule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width
        val early = width()
        composeRule.mainClock.advanceTimeBy(600)
        assertTrue("reduced motion must settle without a spatial spring", abs(early - width()) <= 1f)
        composeRule.onNodeWithTag("activity_panel_MUSIC").assertExists()
        composeRule.mainClock.autoAdvance = true
        c.stopTestMode()
    }

    @Test fun musicPanelLightShowActuallyChangesPixels() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        var host: android.view.View? = null
        composeRule.setContent {
            host = androidx.compose.ui.platform.LocalView.current
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            DynovaTheme(settings = settings) {
                Box(Modifier.width(388.dp).height(320.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(presentation, settings, c, c.artworkCache, QuickActionState(), true, 388.dp)
                }
            }
        }
        composeRule.runOnIdle { c.startTestScenario(TestScenario.MUSIC); c.onShortTap() }
        composeRule.mainClock.autoAdvance = false
        fun frame(): android.graphics.Bitmap {
            val v = requireNotNull(host)
            val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
            composeRule.runOnIdle { v.draw(android.graphics.Canvas(bmp)) }
            return bmp
        }
        composeRule.mainClock.advanceTimeBy(300)
        val first = frame()
        composeRule.mainClock.advanceTimeBy(1800)
        val second = frame()
        var changed = 0
        for (y in 0 until minOf(first.height, 300) step 2) {
            for (x in 0 until first.width step 2) {
                if (first.getPixel(x, y) != second.getPixel(x, y)) changed++
            }
        }
        first.recycle(); second.recycle()
        composeRule.mainClock.autoAdvance = true
        assertTrue("music panel frame should visibly animate, changed pixels=$changed", changed > 40)
        c.stopTestMode()
    }

    @Test fun english_morph_keeps_center_anchored() = runMorph(AppLanguage.ENGLISH)
    @Test fun persian_morph_keeps_center_anchored() = runMorph(AppLanguage.PERSIAN)
    @Test fun english_split_morph_keeps_center_anchored() = runMorph(AppLanguage.ENGLISH, TestScenario.MULTI_ISLAND)
    @Test fun persian_split_morph_keeps_center_anchored() = runMorph(AppLanguage.PERSIAN, TestScenario.MULTI_ISLAND)
}

// Re-run the same visual-position regression suite on Android 12 (API 31).
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class PocoAndroid12ComposeMotionTests : DynovaMotionRegressionTests()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class DynovaTypefaceAndIconTests {
    @Test fun bundledPersianAndTabularFacesAreUsable() {
        val root = java.io.File("../designsystem/src/main/res/font")
        val persian = android.graphics.Typeface.createFromFile(java.io.File(root, "estedad_regular.ttf"))
        val textPaint = android.graphics.Paint().apply { typeface = persian; textSize = 48f }
        for (ch in "سلامگچپژ") assertTrue("missing Persian glyph $ch", textPaint.hasGlyph(ch.toString()))
        for (weight in listOf("regular", "medium", "semibold")) {
            val typeface = android.graphics.Typeface.createFromFile(java.io.File(root, "space_grotesk_${weight}.ttf"))
            val paint = android.graphics.Paint().apply { this.typeface = typeface; textSize = 48f; fontFeatureSettings = "'tnum'" }
            val widths = ('0'..'9').map { paint.measureText(it.toString()) }
            assertTrue("$weight tabular digit widths: $widths", requireNotNull(widths.maxOrNull()) - requireNotNull(widths.minOrNull()) < 0.15f)
        }
    }
    @Test fun transportIconsHaveStandardVectorGrid() {
        val icons = listOf(com.dynova.designsystem.DynovaIcons.Play, com.dynova.designsystem.DynovaIcons.Pause,
            com.dynova.designsystem.DynovaIcons.SkipPrevious, com.dynova.designsystem.DynovaIcons.SkipNext,
            com.dynova.designsystem.DynovaIcons.Bell, com.dynova.designsystem.DynovaIcons.MusicNote)
        icons.forEach { assertTrue(it.viewportWidth == 24f && it.viewportHeight == 24f) }
    }
}
