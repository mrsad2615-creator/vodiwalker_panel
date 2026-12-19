package com.dynova.testing

import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToKeyAction
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.ActivityVisualProfile
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.IslandVisualSize
import com.dynova.presentation.DynovaAppRoot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w412dp-h915dp-xxhdpi")
class DynovaV620ThemeUiTests {
    @get:Rule val rule = createComposeRule()

    @Test fun applyingNoirOnHomePreservesUserProfilesAndPosition() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val profiles = mapOf(ActivityVisualCategory.MUSIC to mapOf(IslandVisualSize.MEDIUM to
            ActivityVisualProfile(accent = ActivityAccent.OCEAN, motionEnabled = false)))
        h.settingsFlow.value = h.settingsFlow.value.copy(themeMode = DynovaThemeMode.OBSIDIAN_CHROME,
            offsetYDp = -7, sizedActivityVisualProfiles = profiles)
        var host: View? = null
        rule.setContent { host = LocalView.current; DynovaAppRoot(h.deps) }
        rule.onNode(hasScrollToKeyAction()).performScrollToKey("noir_glass")
        rule.onNodeWithText("فعال‌کردن شیشهٔ مشکی").performScrollTo()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("فعال‌کردن شیشهٔ مشکی").performClick()
        rule.waitForIdle()
        assertEquals(DynovaThemeMode.NOIR_GLASS, h.settingsFlow.value.themeMode)
        assertEquals(-7, h.settingsFlow.value.offsetYDp)
        assertEquals(profiles, h.settingsFlow.value.sizedActivityVisualProfiles)
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        rule.onAllNodesWithText("جزیرهٔ پویا")[0].assertIsDisplayed()
        val v = requireNotNull(host).rootView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File("/var/tmp/qa_screenshots/v620_noir_home.png").apply { parentFile?.mkdirs() }).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
