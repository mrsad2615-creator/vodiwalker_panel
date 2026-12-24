package com.dynova.testing

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.engine.resolveExpandedPanelWidthDp
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.forIslandRendering
import com.dynova.domain.model.visualCategory
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.json.JSONObject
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
class SharedIslandPanelMatrixTests {
    @get:Rule val rule = createComposeRule()

    @Test fun standardIslandRendersAllTenWebPanels() = verifyPanels(titanium = false)
    @Test fun titaniumIslandRendersAllTenWebPanels() = verifyPanels(titanium = true)

    private fun verifyPanels(titanium: Boolean) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(
            AppLanguage.ENGLISH,
            true,
            sdkInt = NativeParityFixture.apiLevel,
            clock = FakeClockProvider(
                elapsedMs = NativeParityFixture.captureElapsedRealtimeMs,
                wallMs = NativeParityFixture.captureWallTimeEpochMs
            )
        )
        val initialSettings = harness.settingsFlow.value
        harness.settingsFlow.value = initialSettings.copy(
            themeMode = DynovaThemeMode.valueOf(NativeParityFixture.themeModeName),
            titanium = initialSettings.titanium.copy(reducedMotion = NativeParityFixture.json.getJSONObject("app").getBoolean("reducedMotion"))
        )
        val coordinator = harness.deps.coordinator
        val initial = harness.settingsFlow.value
        harness.settingsFlow.value = initial.copy(titanium = initial.titanium.copy(enabled = titanium, reducedMotion = true))
        lateinit var host: View
        var density = 1f
        rule.setContent {
            host = LocalView.current
            density = LocalDensity.current.density
            val settings by harness.settingsFlow.collectAsState()
            val presentation by coordinator.presentation.collectAsState()
            val actions by coordinator.quickActionState.collectAsState()
            val rendering = settings.forIslandRendering()
            DynovaTheme(settings = rendering, animateThemeTransition = false) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .size(NativeParityFixture.contentWidthDp.dp, NativeParityFixture.contentHeightDp.dp)
                            .background(Color(0xFF202020))
                            .padding(top = 12.dp),
                        contentAlignment = androidx.compose.ui.Alignment.TopCenter
                    ) {
                        DynovaIslandCapsule(
                            presentation = presentation,
                            settings = rendering,
                            coordinator = coordinator,
                            artworkCache = coordinator.artworkCache,
                            quickActionState = actions,
                            screenInteractive = true,
                            maxAvailableWidth = NativeParityFixture.maxIslandWidthDp.dp,
                            isInlinePreview = true
                        )
                    }
                }
            }
        }
        for ((scenario, category) in scenes) {
            rule.runOnIdle { coordinator.previewTestScenario(scenario, IslandVisualSize.LARGE) }
            rule.mainClock.advanceTimeBy(800L)
            val panel = rule.onNodeWithTag("activity_panel_${category.name}", useUnmergedTree = true)
            panel.assertExists()
            assertEquals("Active scenario for $category", scenario, coordinator.activeTestScenario.value)
            val bounds = panel.fetchSemanticsNode().boundsInRoot
            val scrollViewport = rule.onNodeWithTag("expanded_panel_scroll_viewport", useUnmergedTree = true)
                .fetchSemanticsNode()
            val scrollViewportBounds = scrollViewport.boundsInRoot
            val scrollRange = runCatching {
                scrollViewport.config[SemanticsProperties.VerticalScrollAxisRange]
            }.getOrNull()
            val maxScrollPx = scrollRange?.maxValue?.invoke() ?: 0f
            val componentGeometry = JSONObject()
                .put("panelBoundsPx", JSONObject()
                    .put("left", bounds.left).put("top", bounds.top)
                    .put("right", bounds.right).put("bottom", bounds.bottom))
                .put("scrollViewportBoundsPx", JSONObject()
                    .put("left", scrollViewportBounds.left).put("top", scrollViewportBounds.top)
                    .put("right", scrollViewportBounds.right).put("bottom", scrollViewportBounds.bottom))
                .put("scrollContentHeightPx", scrollViewportBounds.height + maxScrollPx)
                .put("scrollOffsetPx", scrollRange?.value?.invoke() ?: 0f)
                .put("scrollMaxPx", maxScrollPx)
            val componentTags = buildList {
                add("panel_datum_row")
                if (scenario != TestScenario.TIMER) add("expanded_panel_top_bar")
                if (scenario == TestScenario.TIMER) {
                    addAll(listOf(
                        "island_sample_badge", "timer_console", "timer_header", "timer_gauge",
                        "timer_time_readout", "timer_telemetry", "timer_duration_value",
                        "timer_progress_spine", "timer_progress_track", "timer_actions",
                        "timer_button_pause", "timer_button_add_minute"
                    ))
                }
            }
            var previousComponentBottom: Float? = null
            componentTags.forEach { tag ->
                val component = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
                val rect = component.boundsInRoot
                val intersectsViewport = rect.right > scrollViewportBounds.left && rect.left < scrollViewportBounds.right &&
                    rect.bottom > scrollViewportBounds.top && rect.top < scrollViewportBounds.bottom
                val geometry = JSONObject()
                    .put("xPx", rect.left - bounds.left)
                    .put("yPx", rect.top - bounds.top)
                    .put("widthPx", rect.width)
                    .put("heightPx", rect.height)
                    .put("visibleInsidePanel", rect.left >= bounds.left - 1f && rect.top >= bounds.top - 1f &&
                        rect.right <= bounds.right + 1f && rect.bottom <= bounds.bottom + 1f)
                    .put("fullyInsideScrollViewport", rect.left >= scrollViewportBounds.left - 1f &&
                        rect.top >= scrollViewportBounds.top - 1f && rect.right <= scrollViewportBounds.right + 1f &&
                        rect.bottom <= scrollViewportBounds.bottom + 1f)
                    .put("intersectsScrollViewport", intersectsViewport)
                previousComponentBottom?.let { geometry.put("verticalGapFromPreviousPx", rect.top - it) }
                componentGeometry.put(tag, geometry)
                previousComponentBottom = rect.bottom
            }
            componentGeometry
                .put("scrollViewportHeightPx", scrollViewportBounds.height)
                .put("scrollViewportHeightDp", scrollViewportBounds.height / density)
                .put("scrollContentHeightDp", (scrollViewportBounds.height + maxScrollPx) / density)
                .put("scrollRangeAvailable", scrollRange != null)
            val active = coordinator.presentation.value.primaryActivity
            val renderSettings = harness.settingsFlow.value.forIslandRendering()
            val expectedPanelWidthDp = resolveExpandedPanelWidthDp(
                category = active?.visualCategory(),
                settings = renderSettings,
                maxAvailableWidthDp = NativeParityFixture.maxIslandWidthDp,
                screenWidthDp = NativeParityFixture.widthDp.toFloat(),
                callStatus = (active as? IslandActivity.Call)?.callStatus,
                notificationHasQuickOtp = (active as? IslandActivity.Notification)?.let {
                    it.otpCode != null && !it.isContentRedacted && renderSettings.otpQuickCopyEnabled
                } == true,
                connectivityKind = (active as? IslandActivity.Connectivity)?.kind
            )
            assertEquals(
                "$scenario mode=$titanium panel width must follow the content-width policy",
                expectedPanelWidthDp,
                bounds.width / density,
                1f
            )
            if (scenario == TestScenario.TIMER) {
                val timer = active as IslandActivity.Timer
                val remainingMs = (timer.targetElapsedMs - coordinator.clock.elapsedRealtime()).coerceAtLeast(0L)
                val expectedEnd = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                    .format(java.util.Date(coordinator.clock.currentTimeMillis() + remainingMs))
                rule.onNodeWithText("Ends $expectedEnd", useUnmergedTree = true).assertExists()
                listOf(
                    "island_sample_badge", "timer_gauge", "timer_time_readout", "timer_telemetry",
                    "timer_progress_spine", "timer_actions", "timer_button_pause", "timer_button_add_minute"
                ).forEach { tag -> rule.onNodeWithTag(tag, useUnmergedTree = true).assertExists() }
            }
            rule.runOnIdle {
                saveNativeParityCapture(
                    host,
                    bounds,
                    if (titanium) "panels-titanium" else "panels-standard",
                    scenario.name,
                    componentGeometry = if (scenario == TestScenario.TIMER) componentGeometry else null
                )
            }
        }
    }

    private val scenes = listOf(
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
}
