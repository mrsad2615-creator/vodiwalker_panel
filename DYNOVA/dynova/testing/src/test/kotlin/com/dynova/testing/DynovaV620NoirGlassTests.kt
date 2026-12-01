package com.dynova.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaColorSchemes
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.QuickActionState
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Pixel-level software rendering audit; it does not simulate MIUI or a real camera. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w412dp-h915dp-xxhdpi")
class DynovaV620NoirGlassTests {
    @get:Rule val rule = createComposeRule()

    @Test fun noirTextHasContrastOnItsBaseSurfaces() {
        val c = DynovaColorSchemes.NoirGlass
        fun ratio(a: Color, b: Color): Float {
            val hi = maxOf(a.luminance(), b.luminance())
            val lo = minOf(a.luminance(), b.luminance())
            return (hi + 0.05f) / (lo + 0.05f)
        }
        assertTrue(ratio(c.textHeadline, c.surfaceBase) >= 4.5f)
        assertTrue(ratio(c.textSecondary, c.surfaceElevated) >= 4.5f)
        assertEquals(DynovaThemeMode.NOIR_GLASS, c.mode)
    }

    @Test fun expandedNotificationShieldsWallpaperAcrossThemesAndOpacitySettings() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        val bg = mutableStateOf(Color.Red)
        var host: View? = null
        rule.setContent {
            host = LocalView.current
            val settings by h.settingsFlow.collectAsState()
            val pres by c.presentation.collectAsState()
            DynovaTheme(settings = settings) {
                Box(Modifier.size(388.dp, 300.dp).background(bg.value), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(pres, settings, c, c.artworkCache, QuickActionState(),
                        screenInteractive = true, maxAvailableWidth = 360.dp, cutoutTopClearanceDp = 26.dp,
                        cutoutCenterGapDp = 34.dp)
                }
            }
        }
        rule.runOnIdle { c.previewTestScenario(TestScenario.NOTIFICATION, IslandVisualSize.LARGE) }
        for (mode in DynovaThemeMode.values()) for (opacity in listOf(0.85f, 0.99f)) {
            rule.runOnIdle {
                h.settingsFlow.value = h.settingsFlow.value.copy(themeMode = mode, glassOpacity = opacity,
                    pureOledBlackCapsule = false, edgeGlowEnabled = false, ambientLightSweep = false)
                bg.value = Color.Red
            }
            rule.mainClock.advanceTimeBy(1000)
            rule.waitForIdle()
            val v = requireNotNull(host)
            val bounds = rule.onNodeWithTag("dynova_morph_shell").fetchSemanticsNode().boundsInRoot
            val x = ((bounds.left + bounds.right) / 2).toInt()
            val y = (bounds.top + 13f * v.resources.displayMetrics.density).toInt()
            fun image(): Bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
            val red = image()
            rule.runOnIdle { bg.value = Color.Blue }
            rule.waitForIdle()
            val blue = image()
            assertNotEquals("wallpaper actually changed", red.getPixel(1, 1), blue.getPixel(1, 1))
            assertEquals("$mode $opacity must not mix underlying wallpaper into settled card", red.getPixel(x, y), blue.getPixel(x, y))
            if (mode == DynovaThemeMode.NOIR_GLASS && opacity == 0.85f) {
                FileOutputStream(File("/var/tmp/qa_screenshots/v620_noir_expanded.png").apply { parentFile?.mkdirs() }).use {
                    blue.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }
}
