package com.dynova.testing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.ConcertPalette
import com.dynova.designsystem.dynovaEdgeLightShow
import com.dynova.domain.model.EdgeLightShowMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31])
class DynovaV604LightingTests {
    @get:Rule val composeRule = createComposeRule()
    @Test fun newModesRenderColoredRimAndPreserveDarkCenter() {
        var mode by mutableStateOf(EdgeLightShowMode.VELVET_GLOW)
        var view: android.view.View? = null
        composeRule.setContent {
            view = LocalView.current
            Box(Modifier.width(240.dp).height(44.dp).testTag("light-preview")
                .dynovaEdgeLightShow(22.dp, mode, ConcertPalette.DefaultStudio,
                    isMusicDancing = true, intensity = 0.9f, animateContinuously = false)
                .background(Color.Black))
        }
        for (style in listOf(EdgeLightShowMode.VELVET_GLOW, EdgeLightShowMode.TWIN_COMETS)) {
            composeRule.runOnIdle { mode = style }
            composeRule.waitForIdle()
            val rect = composeRule.onNodeWithTag("light-preview").fetchSemanticsNode().boundsInRoot
            var bitmap: Bitmap? = null
            composeRule.runOnIdle {
                val v = requireNotNull(view)
                bitmap = Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                v.draw(Canvas(requireNotNull(bitmap)))
            }
            val bmp = requireNotNull(bitmap)
            val cx = rect.center.x.toInt().coerceIn(0, bmp.width - 1)
            val cy = rect.center.y.toInt().coerceIn(0, bmp.height - 1)
            val center = bmp.getPixel(cx, cy)
            assertTrue("$style center must stay dark", android.graphics.Color.red(center) < 13 && android.graphics.Color.green(center) < 13 && android.graphics.Color.blue(center) < 13)
            var lit = 0
            for (y in rect.top.toInt().coerceAtLeast(0) until rect.bottom.toInt().coerceAtMost(bmp.height))
                for (x in rect.left.toInt().coerceAtLeast(0) until rect.right.toInt().coerceAtMost(bmp.width)) {
                    val c = bmp.getPixel(x, y)
                    if (android.graphics.Color.red(c) > 10 || android.graphics.Color.green(c) > 10 || android.graphics.Color.blue(c) > 10) lit++
                }
            assertTrue("$style should draw a visible colored rim (lit=$lit)", lit > 20)
        }
    }
}
