package com.dynova.testing

import com.dynova.domain.model.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Settings repair.
 *
 * `sanitized()` is what runs after the preference store is read. The store is plain
 * DataStore keys with no schema, so any of these values can arrive out of range: an old
 * build that allowed a wider slider, a hand-edited config, a restored backup, a
 * partially-written commit. Nothing here may throw, and nothing may stay out of range —
 * an out-of-range offset puts the island off the screen, an out-of-range width makes it
 * unreadable, and a zero `autoCollapseSeconds` is the documented "never collapse" value.
 *
 * The settings above the island's own three classes are the ones that silently regress,
 * so they are pinned too: priority order, privacy default, and the master switches.
 */
class SettingsSanitizeTests {

    // ---------------------------------------------------------------- geometry clamping

    @Test
    fun islandWidthIsClampedToTheUsableRange() {
        val s = TitaniumIslandSettings()
        assertEquals("too narrow", 132, s.copy(widthDp = 10).sanitized().widthDp)
        assertEquals("too wide", 300, s.copy(widthDp = 9_999).sanitized().widthDp)
        assertEquals("in range is untouched", 220, s.copy(widthDp = 220).sanitized().widthDp)
    }

    @Test
    fun islandHeightIsClampedToTheUsableRange() {
        val s = TitaniumIslandSettings()
        assertEquals(28, s.copy(heightDp = 1).sanitized().heightDp)
        assertEquals(56, s.copy(heightDp = 500).sanitized().heightDp)
        assertEquals(40, s.copy(heightDp = 40).sanitized().heightDp)
    }

    @Test
    fun thePanelMayNotBePushedOffTheScreen() {
        val s = TitaniumIslandSettings()
        assertEquals("far left", -140, s.copy(offsetXDp = -9_000).sanitized().offsetXDp)
        assertEquals("far right", 140, s.copy(offsetXDp = 9_000).sanitized().offsetXDp)
        assertEquals("above", -32, s.copy(offsetYDp = -9_000).sanitized().offsetYDp)
        assertEquals("below", 120, s.copy(offsetYDp = 9_000).sanitized().offsetYDp)
    }

    @Test
    fun thePanelWidthFractionStaysSane() {
        val s = TitaniumIslandSettings()
        assertEquals(0.80f, s.copy(panelWidthFraction = 0.1f).sanitized().panelWidthFraction, 1e-6f)
        assertEquals(0.98f, s.copy(panelWidthFraction = 5f).sanitized().panelWidthFraction, 1e-6f)
    }

    @Test
    fun aNonFiniteFloatIsReplacedByItsDefault() {
        val s = TitaniumIslandSettings()
        val sanitized = s.copy(
            panelWidthFraction = Float.NaN,
            edgeIntensity = Float.POSITIVE_INFINITY,
            glassOpacity = Float.NEGATIVE_INFINITY
        ).sanitized()
        assertEquals("NaN fraction falls back to 0.90", 0.90f, sanitized.panelWidthFraction, 1e-6f)
        assertEquals("infinite edge falls back to 0.38", 0.38f, sanitized.edgeIntensity, 1e-6f)
        assertEquals("negative infinite glass falls back to 0.96", 0.96f, sanitized.glassOpacity, 1e-6f)
    }

    @Test
    fun opacityNeverReachesFullTransparencyOrFullOpaqueness() {
        val s = TitaniumIslandSettings()
        assertEquals(0.85f, s.copy(glassOpacity = 0f).sanitized().glassOpacity, 1e-6f)
        assertEquals(0.99f, s.copy(glassOpacity = 1f).sanitized().glassOpacity, 1e-6f)
    }

    // ---------------------------------------------------------------- the collapse timer

    @Test
    fun zeroMeansNeverCollapseAndIsPreserved() {
        val s = TitaniumIslandSettings()
        assertEquals("0 is the documented 'off' value", 0, s.copy(autoCollapseSeconds = 0).sanitized().autoCollapseSeconds)
        assertEquals("negative is treated as off, not clamped to 4", 0, s.copy(autoCollapseSeconds = -5).sanitized().autoCollapseSeconds)
    }

    @Test
    fun aShortCollapseDelayIsRaisedToTheFloor() {
        val s = TitaniumIslandSettings()
        assertEquals("1s would flicker", 4, s.copy(autoCollapseSeconds = 1).sanitized().autoCollapseSeconds)
        assertEquals("2s would flicker", 4, s.copy(autoCollapseSeconds = 2).sanitized().autoCollapseSeconds)
        assertEquals("3s would flicker", 4, s.copy(autoCollapseSeconds = 3).sanitized().autoCollapseSeconds)
    }

    @Test
    fun aLongCollapseDelayIsCapped() {
        val s = TitaniumIslandSettings()
        assertEquals(20, s.copy(autoCollapseSeconds = 300).sanitized().autoCollapseSeconds)
        assertEquals("in range is untouched", 12, s.copy(autoCollapseSeconds = 12).sanitized().autoCollapseSeconds)
    }

    // ---------------------------------------------------------------- priority order

    @Test
    fun aCompletePriorityOrderIsKept() {
        val order = listOf(PriorityCategory.CALL, PriorityCategory.NOTIFICATION, PriorityCategory.MUSIC,
            PriorityCategory.FINISHING_TIMER, PriorityCategory.RUNNING_TIMER, PriorityCategory.BATTERY,
            PriorityCategory.CONNECTIVITY)
        assertEquals(order, TitaniumIslandSettings().copy(priorityOrder = order).sanitized().priorityOrder)
    }

    @Test
    fun aPartialPriorityOrderIsCompleted() {
        val sanitized = TitaniumIslandSettings()
            .copy(priorityOrder = listOf(PriorityCategory.MUSIC, PriorityCategory.CALL))
            .sanitized()
        assertEquals("the user's two choices lead", PriorityCategory.MUSIC, sanitized.priorityOrder.first())
        assertEquals(PriorityCategory.CALL, sanitized.priorityOrder[1])
        assertEquals("every category is present exactly once",
            PriorityCategory.values().size, sanitized.priorityOrder.distinct().size)
        assertEquals(PriorityCategory.values().size, sanitized.priorityOrder.size)
    }

    @Test
    fun aDuplicatedPriorityOrderIsDeduplicated() {
        val sanitized = TitaniumIslandSettings()
            .copy(priorityOrder = List(12) { PriorityCategory.CALL })
            .sanitized().priorityOrder
        assertEquals("calls appear once", 1, sanitized.count { it == PriorityCategory.CALL })
        assertEquals(PriorityCategory.values().size, sanitized.size)
    }

    @Test
    fun anEmptyPriorityOrderBecomesTheDefault() {
        val sanitized = TitaniumIslandSettings().copy(priorityOrder = emptyList()).sanitized().priorityOrder
        assertEquals(TitaniumIslandSettings.defaultTitaniumPriorityOrder(), sanitized)
    }

    @Test
    fun theDefaultOrderPutsCallsFirst() {
        // A call is the only event with a person waiting on the other end.
        assertEquals(PriorityCategory.CALL, TitaniumIslandSettings.defaultTitaniumPriorityOrder().first())
    }

    // ---------------------------------------------------------------- movie mode

    @Test
    fun movieModeOffIsOff() {
        val s = TitaniumIslandSettings(enabled = false)
        assertFalse("a disabled island has no movie mode", s.copy(movieUntilEpochMs = -1L).movieModeActive(1_000L))
    }

    @Test
    fun anOpenEndedMovieModeNeverExpires() {
        val s = TitaniumIslandSettings(enabled = true, movieUntilEpochMs = -1L)
        assertTrue("until further notice", s.movieModeActive(1_000L))
        assertTrue("still on in a year", s.movieModeActive(1_000L + 31_536_000_000L))
    }

    @Test
    fun aTimedMovieModeExpiresOnItsMinute() {
        val s = TitaniumIslandSettings(enabled = true, movieUntilEpochMs = 60_000L)
        assertTrue("just before", s.movieModeActive(59_999L))
        assertFalse("exactly on the boundary it is over", s.movieModeActive(60_000L))
        assertFalse("after", s.movieModeActive(60_001L))
    }

    @Test
    fun theZeroSentinelIsNotAMovieMode() {
        val s = TitaniumIslandSettings(enabled = true, movieUntilEpochMs = 0L)
        assertFalse("0 is 'no movie', as the default constructor uses it", s.movieModeActive(1_000L))
    }

    @Test
    fun aNegativeMovieDeadlineIsFlooredToTheSentinel() {
        val s = TitaniumIslandSettings().copy(movieUntilEpochMs = -99_999L).sanitized()
        assertEquals("anything negative means open-ended", -1L, s.movieUntilEpochMs)
    }

    @Test
    fun movieDurationIsCappedBelowADay() {
        val s = TitaniumIslandSettings()
        assertEquals("a full day would overlap the next", 1439, s.copy(movieDurationMinutes = 5_000).sanitized().movieDurationMinutes)
        assertEquals("negative is zero", 0, s.copy(movieDurationMinutes = -30).sanitized().movieDurationMinutes)
        assertEquals("90 minutes is fine", 90, s.copy(movieDurationMinutes = 90).sanitized().movieDurationMinutes)
    }

    // ---------------------------------------------------------------- legacy additions

    @Test
    fun rimIntensityIsClampedAndRepaired() {
        val l = LegacyIslandAdditions()
        assertEquals(0f, l.copy(rimIntensity = -1f).sanitized().rimIntensity, 1e-6f)
        assertEquals(1f, l.copy(rimIntensity = 4f).sanitized().rimIntensity, 1e-6f)
        assertEquals(0.38f, l.copy(rimIntensity = Float.NaN).sanitized().rimIntensity, 1e-6f)
        assertEquals(0.6f, l.copy(rimIntensity = 0.6f).sanitized().rimIntensity, 1e-6f)
    }

    @Test
    fun legacySanitizeTouchesOnlyTheThreeRiskFields() {
        val l = LegacyIslandAdditions(
            compactMusicPanel = true, metallicRim = true, notificationAppIcon = true,
            countdownEnabled = false, stopwatchEnabled = false
        )
        val sanitized = l.sanitized()
        assertEquals("booleans are user intent, not ranges", l, sanitized)
    }

    // ---------------------------------------------------------------- overall defaults

    @Test
    fun sanitizingTwiceIsTheSameAsSanitizingOnce() {
        // idempotence: the DataStore re-sanitizes on every write, so a second pass that
        // changed anything would drift the user's config a little more each restart
        val wild = TitaniumIslandSettings(
            widthDp = 9_000, heightDp = -5, offsetXDp = 50_000, offsetYDp = -50_000,
            autoCollapseSeconds = 2, panelWidthFraction = Float.NaN,
            priorityOrder = listOf(PriorityCategory.CALL, PriorityCategory.CALL)
        )
        val once = wild.sanitized()
        assertEquals(once, once.sanitized())
    }

    @Test
    fun theDefaultSettingsAreAlreadyClean() {
        val defaults = TitaniumIslandSettings()
        assertEquals("a fresh install needs no repair", defaults, defaults.sanitized())
    }

    @Test
    fun thePrivacyDefaultIsLockScreenOnly() {
        // the safest default is the one that hides content only where it can be seen by others
        assertEquals(PrivacyMode.LOCKSCREEN_ONLY, DynovaSettings().privacyMode)
    }
}
