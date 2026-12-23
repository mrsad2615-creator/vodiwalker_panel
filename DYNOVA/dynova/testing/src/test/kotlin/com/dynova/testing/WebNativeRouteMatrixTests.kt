package com.dynova.testing

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.presentation.DynovaAppRoot
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class WebNativeRouteMatrixTests {
    @get:Rule val rule = createComposeRule()

    @After fun clearFakeOverlayWindow() {
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.SUPER_STATUS_BAR, attached = false)
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.FLOATING_SAFE, attached = false)
    }

    @Test fun everyWebRouteOpensFromItsNativeEntryInEnglish() = verify(AppLanguage.ENGLISH)
    @Test fun everyWebRouteOpensFromItsNativeEntryInPersian() = verify(AppLanguage.PERSIAN)
    @Test fun dashboardActivitiesQuickStartOpensItsRoute() = verifyQuickStart("Activities and panels", "ACTIVITIES")
    @Test fun dashboardPermissionsQuickStartOpensItsRoute() = verifyQuickStart("Permissions", "PERMISSIONS")

    private fun verifyQuickStart(label: String, route: String) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true, sdkInt = NativeParityFixture.apiLevel, attachOverlayWindow = true)
        val initialSettings = harness.settingsFlow.value
        harness.settingsFlow.value = initialSettings.copy(
            themeMode = DynovaThemeMode.valueOf(NativeParityFixture.themeModeName),
            titanium = initialSettings.titanium.copy(reducedMotion = NativeParityFixture.json.getJSONObject("app").getBoolean("reducedMotion"))
        )
        rule.setContent { DynovaAppRoot(harness.deps) }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("home_quick_start")
        rule.waitForIdle()
        rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag("screen_DASHBOARD"))).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("screen_$route", useUnmergedTree = true).assertExists()
    }

    private fun verify(language: AppLanguage) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(language, true, sdkInt = NativeParityFixture.apiLevel, attachOverlayWindow = true)
        val initialSettings = harness.settingsFlow.value
        harness.settingsFlow.value = initialSettings.copy(
            themeMode = DynovaThemeMode.valueOf(NativeParityFixture.themeModeName),
            titanium = initialSettings.titanium.copy(reducedMotion = NativeParityFixture.json.getJSONObject("app").getBoolean("reducedMotion"))
        )
        val fa = language == AppLanguage.PERSIAN
        lateinit var host: View
        rule.setContent { host = LocalView.current; DynovaAppRoot(harness.deps) }
        val captured = mutableSetOf<String>()
        fun verifyAndCapture(name: String) {
            assertScreen(name)
            if (captured.add(name)) rule.runOnIdle { saveNativeParityCapture(host, if (fa) "routes-fa" else "routes-en", name) }
        }
        verifyAndCapture("DASHBOARD")
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("activity_hub")
        rule.onNode(hasText(if (fa) "جزیرهٔ زنده" else "Live island") and hasAnyAncestor(hasTestTag("screen_DASHBOARD"))).assertExists()
        clickInScreen("DASHBOARD", if (fa) "مرکز فعالیت‌ها" else "Activity hub")
        verifyAndCapture("ACTIVITY_HUB")
        rule.onNodeWithTag("navigation_ACTIVITIES").performClick()
        verifyAndCapture("ACTIVITIES")
        for (route in settingsRoutes) {
            rule.onNodeWithTag("navigation_SETTINGS").performClick()
            verifyAndCapture("SETTINGS")
            rule.onNode(hasScrollToIndexAction()).performScrollToKey(route.section)
            clickInScreen("SETTINGS", if (fa) route.fa else route.en)
            verifyAndCapture(route.target)
        }
    }

    private fun assertScreen(name: String) {
        rule.waitForIdle()
        rule.onNodeWithTag("screen_$name", useUnmergedTree = true).assertExists()
    }

    private fun clickInScreen(screen: String, label: String) {
        rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag("screen_$screen"))).performScrollTo().performClick()
    }

    private data class Route(val section: String, val target: String, val en: String, val fa: String)

    private val settingsRoutes = listOf(
        Route("settings_island", "TITANIUM", "Titanium Island", "جزیرهٔ تیتانیوم"),
        Route("settings_island", "LEGACY_ADDITIONS", "Original island additions", "امکانات تازهٔ جزیرهٔ قبلی"),
        Route("settings_island", "PROFILES", "Saved island profiles", "نمایه‌های ذخیره‌شده"),
        Route("settings_look_sound", "APPEARANCE", "Appearance & language", "ظاهر و زبان"),
        Route("settings_look_sound", "MUSIC", "Music", "موسیقی"),
        Route("settings_look_sound", "NOTIFICATIONS", "Notifications", "اعلان‌ها"),
        Route("settings_privacy_control", "CUSTOMIZATION", "Position & gestures", "جایگاه و ژست‌ها"),
        Route("settings_privacy_control", "PERMISSIONS", "Permissions", "دسترسی‌ها"),
        Route("settings_privacy_control", "DIAGNOSTICS", "Diagnostics", "عیب‌یابی")
    )
}
