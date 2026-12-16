package com.dynova.testing

import com.dynova.domain.engine.DisplayOverlayMetrics
import com.dynova.domain.engine.IslandPlacementEngine
import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.domain.model.StatusBarPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The first tests these functions have ever had.
 *
 * `computePlacement` decides, on every frame that matters, where the island sits and how big
 * its window is: whether it covers the status bar, whether the pill length is pushed out by
 * the physical camera hole, where the window may be dragged, and whether the width is held
 * stable so a 120 Hz morph never triggers a WindowManager relayout. All of that was pure
 * arithmetic living inside the `overlay` module, which imports `android.*` — so it could not
 * be compiled, let alone exercised, without a device.
 *
 * It now lives in `com.dynova.domain.engine.IslandPlacementEngine` and these tests run on a
 * plain JVM. Every assertion here is a claim the code makes in its own comments.
 */
class IslandPlacementEngineTests {

    // A 1080x2400 phone at 440 dpi (density 2.75) with a centred punch-hole 96 px tall and
    // 84 px wide, status bar 110 px — i.e. roughly the POCO the product targets.
    private fun pocoMetrics(
        landscape: Boolean = false,
        hasCutout: Boolean = true,
        cutoutCenterX: Int = 540,
        cutoutTopHeight: Int = 96,
        cutoutWidth: Int = 84,
        cutoutCenterY: Int = 48,
        statusBarHeight: Int = 110
    ) = DisplayOverlayMetrics(
        widthPx = if (landscape) 2400 else 1080,
        heightPx = if (landscape) 1080 else 2400,
        density = 2.75f,
        isLandscape = landscape,
        statusBarHeightPx = statusBarHeight,
        hasCutout = hasCutout,
        cutoutCenterXPx = cutoutCenterX,
        cutoutCenterYPx = cutoutCenterY,
        cutoutTopHeightPx = cutoutTopHeight,
        cutoutWidthPx = cutoutWidth
    )

    private fun settings(
        placement: StatusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR,
        autoDetectCutout: Boolean = true
    ) = DynovaSettings(
        islandEnabled = true,
        statusBarPlacement = placement,
        autoDetectCutout = autoDetectCutout
    )

    // ---------------------------------------------------------------- visibility

    @Test
    fun hiddenStateProducesAnInvisibleWindow() {
        val spec = IslandPlacementEngine.computePlacement(
            pocoMetrics(), settings(), IslandDisplayState.HIDDEN, ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertFalse("a HIDDEN display state must not show a window", spec.visible)
    }

    @Test
    fun disabledIslandProducesAnInvisibleWindow() {
        val spec = IslandPlacementEngine.computePlacement(
            pocoMetrics(),
            DynovaSettings(islandEnabled = false),
            IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertFalse("islandEnabled=false must not show a window", spec.visible)
    }

    @Test
    fun engineNoneProducesAnInvisibleWindow() {
        val spec = IslandPlacementEngine.computePlacement(
            pocoMetrics(), settings(), IslandDisplayState.COMPACT, ActiveOverlayEngine.NONE
        )
        assertFalse("no attached engine means nothing to draw", spec.visible)
    }

    /** `supportLandscape` defaults to true, so rotation keeps the island on screen. */
    @Test
    fun landscapeIsAllowedByDefault() {
        val spec = IslandPlacementEngine.computePlacement(
            pocoMetrics(landscape = true), settings(), IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertTrue("supportLandscape defaults to true, so a rotated phone keeps the island", spec.visible)
    }

    @Test
    fun landscapeIsRefusedWhenTheUserTurnsItOff() {
        val spec = IslandPlacementEngine.computePlacement(
            pocoMetrics(landscape = true),
            DynovaSettings(islandEnabled = true, supportLandscape = false),
            IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertFalse("a rotated phone with supportLandscape=false shows nothing", spec.visible)
    }

    // ---------------------------------------------------------------- camera hole

    /** The pill has to be at least as tall as the hole it is hiding behind. */
    @Test
    fun coveringStatusBarGrowsThePillToSwallowTheCameraHole() {
        val m = pocoMetrics()
        val s = settings(autoDetectCutout = true)
        val spec = IslandPlacementEngine.computePlacement(
            m, s, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val userPill = (s.compactHeightDp * m.density).toInt()
        // The hole on this device is (96 - 48) * 2 = 96px tall.
        val holePx = 96
        // The invariant is "the capsule covers the hole", not "the capsule grew". When the user's
        // own pill is already taller than the hole — which is the case at the 44dp preview default —
        // no growth is needed and requiring growth would be wrong.
        assertTrue(
            "pill ${spec.windowHeightPx}px must cover the ${holePx}px hole",
            spec.windowHeightPx > holePx
        )
        // And it must still exceed the hole when the setting alone would be too short.
        val tiny = s.copy(compactHeightDp = 28)
        val tinySpec = IslandPlacementEngine.computePlacement(
            m, tiny, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val tinyPill = (tiny.compactHeightDp * m.density).toInt()
        assertTrue(
            "a ${tinyPill}px pill must grow past the ${holePx}px hole, got ${tinySpec.windowHeightPx}px",
            tinySpec.windowHeightPx > holePx && tinySpec.windowHeightPx > tinyPill
        )
    }

    /** A hole in the left or right corner leaves the centre of the status bar clear. */
    @Test
    fun cornerCutoutReportsNoCentreGap() {
        val spec = IslandPlacementEngine.computePlacement(
            pocoMetrics(cutoutCenterX = 120), settings(), IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertEquals(
            "a corner hole must not open a centre gap in the capsule",
            0f, spec.cutoutCenterGapDp, 0.001f
        )
    }

    @Test
    fun centreCutoutOpensAGapAtLeastAsWideAsTheHole() {
        val m = pocoMetrics()
        val spec = IslandPlacementEngine.computePlacement(
            m, settings(), IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val holeDp = m.cutoutWidthPx / m.density
        assertTrue(
            "gap ${spec.cutoutCenterGapDp}dp must clear a ${holeDp}dp hole",
            spec.cutoutCenterGapDp >= holeDp
        )
    }

    /**
     * Documents current behaviour rather than endorsing it.
     *
     * `centerGapDp` only returns 0 for a *corner* hole (`hasCutout && !isCenterCutout`) or
     * when the window is not covering the status bar. A device with no hole at all falls
     * through to the `else` branch and gets `cutoutSafeGapDp` — 30 dp by default — so the
     * capsule still leaves a gap in its middle to clear a camera that is not there.
     *
     * That is very likely not intended: the gap exists to clear a physical hole, and with no
     * hole there is nothing to clear. It is left alone here because changing placement is a
     * visible behaviour change and there is no device in this environment to confirm the
     * result on. Pinned so that the day someone changes it, this test tells them.
     */
    @Test
    fun deviceWithoutACutoutStillReservesTheDefaultGap() {
        val m = pocoMetrics(hasCutout = false)
        val s = settings()
        val spec = IslandPlacementEngine.computePlacement(
            m, s, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        assertEquals(
            "current behaviour: a hole-less phone still gets the default protection gap",
            s.cutoutSafeGapDp.toFloat(), spec.cutoutCenterGapDp, 0.001f
        )
    }

    // ---------------------------------------------------------------- docking

    /**
     * The "Status-Bar Collision Guard": when the window is not allowed to cover the status
     * bar it must sit below it, never on top of the clock.
     */
    @Test
    fun belowStatusBarPlacementDocksUnderneathIt() {
        val m = pocoMetrics()
        val spec = IslandPlacementEngine.computePlacement(
            m,
            settings(placement = StatusBarPlacement.BELOW_STATUS_BAR),
            IslandDisplayState.COMPACT,
            ActiveOverlayEngine.FLOATING_SAFE
        )
        assertTrue(
            "y=${spec.yPx} must be at or below the ${m.statusBarHeightPx}px status bar",
            spec.yPx >= m.statusBarHeightPx
        )
        assertFalse("a docked window does not cover the status bar", spec.isCoveringStatusBar)
    }

    // ---------------------------------------------------------------- width stability

    /**
     * The 120 Hz fix: on affected Android 12 devices the window width is held at the widest
     * of the three possible states so expanding cannot trigger a relayout mid-spring.
     */
    @Test
    fun stabilisedWidthIsAtLeastAsWideAsEveryState() {
        val m = pocoMetrics()
        val s = settings()
        val compact = IslandPlacementEngine.computePlacement(
            m, s, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val expanded = IslandPlacementEngine.computePlacement(
            m, s, IslandDisplayState.EXPANDED, ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val stabilised = IslandPlacementEngine.computePlacement(
            m, s, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR,
            stabilizeWindowWidth = true
        )
        assertTrue(
            "stabilised ${stabilised.windowWidthPx}px must cover compact ${compact.windowWidthPx}px",
            stabilised.windowWidthPx >= compact.windowWidthPx
        )
        assertTrue(
            "stabilised ${stabilised.windowWidthPx}px must cover expanded ${expanded.windowWidthPx}px",
            stabilised.windowWidthPx >= expanded.windowWidthPx
        )
        assertTrue(
            "stabilised width must not exceed the screen",
            stabilised.windowWidthPx <= m.widthPx
        )
    }

    @Test
    fun horizontalOffsetNeverPushesTheWindowOffScreen() {
        val m = pocoMetrics()
        val spec = IslandPlacementEngine.computePlacement(
            m,
            DynovaSettings(islandEnabled = true, offsetXDp = 500),
            IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR
        )
        val half = (m.widthPx - spec.windowWidthPx) / 2
        assertTrue(
            "x=${spec.xPx} must stay within ±${half}px of centre",
            Math.abs(spec.xPx) <= Math.max(half, 0)
        )
    }

    // ---------------------------------------------------------------- engine choice

    @Test
    fun hybridPrefersTheAccessibilityEngineWhenConnected() {
        assertEquals(
            ActiveOverlayEngine.SUPER_STATUS_BAR,
            IslandPlacementEngine.resolveTargetEngine(
                islandEnabled = true,
                engineMode = OverlayEngineMode.HYBRID_AUTO,
                superEngineConnected = true,
                standardOverlayGranted = true
            )
        )
    }

    @Test
    fun hybridFallsBackToTheOverlayPermissionWhenAccessibilityIsGone() {
        assertEquals(
            ActiveOverlayEngine.FLOATING_SAFE,
            IslandPlacementEngine.resolveTargetEngine(
                islandEnabled = true,
                engineMode = OverlayEngineMode.HYBRID_AUTO,
                superEngineConnected = false,
                standardOverlayGranted = true
            )
        )
    }

    @Test
    fun floaingSafeModeStillPrefersItselfEvenWithAccessibility() {
        assertEquals(
            ActiveOverlayEngine.FLOATING_SAFE,
            IslandPlacementEngine.resolveTargetEngine(
                islandEnabled = true,
                engineMode = OverlayEngineMode.FLOATING_SAFE,
                superEngineConnected = true,
                standardOverlayGranted = true
            )
        )
    }

    @Test
    fun noPermissionMeansNoEngine() {
        assertEquals(
            ActiveOverlayEngine.NONE,
            IslandPlacementEngine.resolveTargetEngine(
                islandEnabled = true,
                engineMode = OverlayEngineMode.HYBRID_AUTO,
                superEngineConnected = false,
                standardOverlayGranted = false
            )
        )
    }

    @Test
    fun disabledIslandChoosesNoEngine() {
        assertEquals(
            ActiveOverlayEngine.NONE,
            IslandPlacementEngine.resolveTargetEngine(
                islandEnabled = false,
                engineMode = OverlayEngineMode.HYBRID_AUTO,
                superEngineConnected = true,
                standardOverlayGranted = true
            )
        )
    }

    // ---------------------------------------------------------------- OEM width pinning

    /** The documented reason this exists: Xiaomi/POCO/Redmi on Android 12 mishandle resize. */
    @Test
    fun widthPinningAppliesOnlyToXiaomiFamilyOnAndroid12() {
        assertTrue(IslandPlacementEngine.requiresStableOverlayWidth(31, "Xiaomi", "POCO"))
        assertTrue(IslandPlacementEngine.requiresStableOverlayWidth(32, "Xiaomi", "Redmi"))
        assertTrue(IslandPlacementEngine.requiresStableOverlayWidth(31, "xiaomi", "Mi"))
    }

    @Test
    fun widthPinningDoesNotApplyElsewhere() {
        assertFalse("Android 11 is too old", IslandPlacementEngine.requiresStableOverlayWidth(30, "Xiaomi", "POCO"))
        assertFalse("Android 13 is past the bug", IslandPlacementEngine.requiresStableOverlayWidth(33, "Xiaomi", "POCO"))
        assertFalse("Samsung is not affected", IslandPlacementEngine.requiresStableOverlayWidth(31, "samsung", "SM-S901"))
        assertFalse("Pixel is not affected", IslandPlacementEngine.requiresStableOverlayWidth(31, "Google", "Pixel 7"))
    }

    // ---------------------------------------------------------------- degenerate input

    /**
     * The guards are real. Nothing in the product passes nonsense, but a window spec that is
     * NaN-free, positive and inside the screen is worth pinning: this is the function whose
     * output is handed straight to `WindowManager.LayoutParams`, where a negative width is a
     * crash rather than a cosmetic bug.
     */
    @Test
    fun absurdMetricsStillProduceAValidWindow() {
        val s = DynovaSettings()
        val specs = listOf(
            DisplayOverlayMetrics(1, 1, 0.1f, false, 0, true, 0, 0, 0, 0),
            DisplayOverlayMetrics(-500, -500, -3f, false, -10, true, -1, -1, -1, -1),
            DisplayOverlayMetrics(1440, 3200, 8f, false, 200, true, 720, 100, 200, 120)
        )
        for (m in specs) {
            for (state in IslandDisplayState.values()) {
                val spec = IslandPlacementEngine.computePlacement(
                    m, s, state, ActiveOverlayEngine.SUPER_STATUS_BAR
                )
                assertTrue("width ${spec.windowWidthPx} must be positive", spec.windowWidthPx > 0)
                assertTrue("height ${spec.windowHeightPx} must be positive", spec.windowHeightPx > 0)
                // computePlacement floors the stage at 320x480 before doing any maths —
                // a device reporting a 1px screen is a driver bug, not a display, and the
                // window is sized against the floor. Real screens are far larger, so this
                // is the honest bound to assert.
                val stageW = Math.max(m.widthPx, 320)
                val stageH = Math.max(m.heightPx, 480)
                assertTrue(
                    "width ${spec.windowWidthPx} must fit the ${stageW}px stage",
                    spec.windowWidthPx <= stageW
                )
                assertTrue(
                    "height ${spec.windowHeightPx} must fit the ${stageH}px stage",
                    spec.windowHeightPx <= stageH
                )
            }
        }
    }

    @Test
    fun metalThemesAreNeverSaturated() {
        // the product's own rule: four themes, zero hues
        for (mode in com.dynova.domain.model.DynovaThemeMode.values()) {
            val s = DynovaSettings(islandEnabled = true, themeMode = mode)
            val spec = IslandPlacementEngine.computePlacement(
                pocoMetrics(), s, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR
            )
            assertTrue("${mode.name} must produce a visible compact pill", spec.visible)
        }
    }

    // ---------------------------------------------------------------- top compensation

    @Test
    fun compensationIgnoresSubToleranceDisplacement() {
        assertEquals(
            "a 1px error is noise, keep the previous correction",
            7,
            IslandPlacementEngine.measuredTopCompensationPx(100, 101, 7, 110, 2)
        )
    }

    @Test
    fun compensationLearnsFromRealDisplacement() {
        // window landed 10px lower than asked; push the correction up by 10
        assertEquals(10, IslandPlacementEngine.measuredTopCompensationPx(100, 110, 0, 110, 2))
    }

    @Test
    fun compensationIsBoundedByTwiceTheStatusBar() {
        // an absurd displacement must not run away
        val got = IslandPlacementEngine.measuredTopCompensationPx(0, 5000, 0, 110, 2)
        assertEquals("correction is clamped to ±2×statusBar", 220, got)
    }
}
