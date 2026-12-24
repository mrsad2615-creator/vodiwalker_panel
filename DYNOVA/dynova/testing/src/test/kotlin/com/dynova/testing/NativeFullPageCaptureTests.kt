package com.dynova.testing

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.forIslandRendering
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.TestScenario
import com.dynova.presentation.DynovaAppRoot
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Viewport panel captures use the shared API-31 xhdpi fixture's 393 dp content width and
 * 817 dp content height so web/native panel bounds are measured under the same viewport budget.
 *
 * The viewport matrix only shows the first screen of each route, so section order below the fold
 * could drift unseen. These renders are review material; no assertion here is a parity verdict.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w411dp-h9000dp-xhdpi")
class NativeFullPageCaptureTests {
    @get:Rule val rule = createComposeRule()

    @After fun clearFakeOverlayWindow() {
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.SUPER_STATUS_BAR, attached = false)
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.FLOATING_SAFE, attached = false)
    }

    @Test fun everyRouteRendersAsOneContinuousPageInEnglish() = capturePages(AppLanguage.ENGLISH)
    @Test fun everyRouteRendersAsOneContinuousPageInPersian() = capturePages(AppLanguage.PERSIAN)
    @Test @Config(qualifiers = "w393dp-h873dp-xhdpi")
    fun everyPanelRendersInBothModesInEnglish() = capturePanels(AppLanguage.ENGLISH)
    @Test @Config(qualifiers = "w393dp-h873dp-xhdpi")
    fun everyPanelRendersInBothModesInPersian() = capturePanels(AppLanguage.PERSIAN)

    private fun capturePages(language: AppLanguage) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(language, true, sdkInt = NativeParityFixture.apiLevel, attachOverlayWindow = true)
        val initialSettings = harness.settingsFlow.value
        harness.settingsFlow.value = initialSettings.copy(
            themeMode = DynovaThemeMode.valueOf(NativeParityFixture.themeModeName),
            titanium = initialSettings.titanium.copy(reducedMotion = NativeParityFixture.json.getJSONObject("app").getBoolean("reducedMotion"))
        )
        val fa = language == AppLanguage.PERSIAN
        lateinit var host: View
        rule.setContent { host = LocalView.current; DynovaAppRoot(harness.deps) }
        fun capture(name: String) {
            rule.waitForIdle()
            rule.onNodeWithTag("screen_$name", useUnmergedTree = true).assertExists()
            val page = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
                .fetchSemanticsNodes().maxBy { it.size.height }
            val bottom = page.children.maxOf { it.boundsInRoot.bottom }
            assertTrue("$name does not fit one page: $bottom", bottom > 200f && bottom < page.boundsInRoot.bottom)
            rule.runOnIdle {
                saveNativeParityCapture(host, if (fa) "routes-fa" else "routes-en", name,
                    root = "native-parity-full", cropHeight = bottom.toInt() + 48)
            }
        }
        fun open(screen: String, label: String) {
            rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag("screen_$screen"))).performClick()
        }
        capture("DASHBOARD")
        open("DASHBOARD", if (fa) "مرکز فعالیت‌ها" else "Activity hub")
        capture("ACTIVITY_HUB")
        rule.onNodeWithTag("navigation_ACTIVITIES").performClick()
        capture("ACTIVITIES")
        rule.onNodeWithTag("navigation_SETTINGS").performClick()
        capture("SETTINGS")
        for ((target, en, persian) in settingsRoutes) {
            rule.onNodeWithTag("navigation_SETTINGS").performClick()
            rule.waitForIdle()
            open("SETTINGS", if (fa) persian else en)
            capture(target)
        }
    }

    private fun capturePanels(language: AppLanguage) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(
            language,
            true,
            sdkInt = NativeParityFixture.apiLevel,
            clock = FakeClockProvider(
                elapsedMs = NativeParityFixture.captureElapsedRealtimeMs,
                wallMs = NativeParityFixture.captureWallTimeEpochMs
            )
        )
        val coordinator = harness.deps.coordinator
        val initial = harness.settingsFlow.value.copy(
            themeMode = DynovaThemeMode.valueOf(NativeParityFixture.themeModeName),
            titanium = harness.settingsFlow.value.titanium.copy(reducedMotion = NativeParityFixture.json.getJSONObject("app").getBoolean("reducedMotion"))
        )
        lateinit var host: View
        rule.setContent {
            host = LocalView.current
            val settings by harness.settingsFlow.collectAsState()
            val presentation by coordinator.presentation.collectAsState()
            val actions by coordinator.quickActionState.collectAsState()
            val rendering = settings.forIslandRendering()
            DynovaTheme(settings = rendering, animateThemeTransition = false) {
                Box(Modifier.size(
                    NativeParityFixture.contentWidthDp.dp,
                    NativeParityFixture.contentHeightDp.dp
                ).background(Color(0xFF202020)).padding(top = 12.dp),
                    contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(presentation = presentation, settings = rendering, coordinator = coordinator,
                        artworkCache = coordinator.artworkCache, quickActionState = actions, screenInteractive = true,
                        maxAvailableWidth = NativeParityFixture.maxIslandWidthDp.dp, isInlinePreview = true)
                }
            }
        }
        rule.runOnIdle { NativeParityFixture.assertHost(host, root = "native-parity") }
        val tag = if (language == AppLanguage.PERSIAN) "fa" else "en"
        for (titanium in listOf(false, true)) for ((scenario, category) in panels) {
            harness.settingsFlow.value = initial.copy(
                titanium = initial.titanium.copy(enabled = titanium, reducedMotion = true))
            rule.runOnIdle { coordinator.previewTestScenario(scenario, IslandVisualSize.LARGE) }
            rule.mainClock.advanceTimeBy(1_600L)
            rule.waitForIdle()
            rule.waitForIdle()
            val panel = rule.onNodeWithTag("activity_panel_${category.name}", useUnmergedTree = true)
            val bounds = panel.fetchSemanticsNode().boundsInRoot
            rule.runOnIdle {
                saveNativeParityCapture(host, bounds,
                    if (titanium) "panels-titanium-$tag" else "panels-standard-$tag",
                    scenario.name, root = "native-parity-full")
            }
        }
    }

    private val panels = listOf(
        TestScenario.MUSIC to ActivityVisualCategory.MUSIC,
        TestScenario.INCOMING_CALL to ActivityVisualCategory.CALL,
        TestScenario.NOTIFICATION to ActivityVisualCategory.NOTIFICATION,
        TestScenario.TIMER to ActivityVisualCategory.TIMER,
        TestScenario.CHARGING to ActivityVisualCategory.BATTERY,
        TestScenario.HEADPHONES to ActivityVisualCategory.CONNECTIVITY,
        TestScenario.VOLUME_HUD to ActivityVisualCategory.VOLUME,
        TestScenario.FOCUS_DND to ActivityVisualCategory.DND,
        TestScenario.RINGER_SILENT to ActivityVisualCategory.RINGER,
        TestScenario.FLASHLIGHT to ActivityVisualCategory.FLASHLIGHT
    )

    private val settingsRoutes = listOf(
        Triple("TITANIUM", "Titanium Island", "جزیرهٔ تیتانیوم"),
        Triple("LEGACY_ADDITIONS", "Original island additions", "امکانات تازهٔ جزیرهٔ قبلی"),
        Triple("PROFILES", "Saved island profiles", "نمایه‌های ذخیره‌شده"),
        Triple("APPEARANCE", "Appearance & language", "ظاهر و زبان"),
        Triple("MUSIC", "Music", "موسیقی"),
        Triple("NOTIFICATIONS", "Notifications", "اعلان‌ها"),
        Triple("CUSTOMIZATION", "Position & gestures", "جایگاه و ژست‌ها"),
        Triple("PERMISSIONS", "Permissions", "دسترسی‌ها"),
        Triple("DIAGNOSTICS", "Diagnostics", "عیب‌یابی")
    )
}
