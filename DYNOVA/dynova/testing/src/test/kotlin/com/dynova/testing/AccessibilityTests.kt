package com.dynova.testing

import com.dynova.domain.engine.Accessibility
import com.dynova.domain.engine.Accessibility.Language
import com.dynova.domain.engine.Accessibility.Urgency
import com.dynova.domain.engine.ContrastAudit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Accessibility as behaviour: scale, contrast, motion, announcements, targets.
 */
class AccessibilityTests {

    // ---- scale -------------------------------------------------------------------------

    @Test
    fun scaleIsClampedToThePlatformRange() {
        assertEquals(Accessibility.MIN_SCALE, Accessibility.clampScale(0.1f), 0.001f)
        assertEquals(Accessibility.MAX_SCALE, Accessibility.clampScale(9f), 0.001f)
        assertEquals(1.5f, Accessibility.clampScale(1.5f), 0.001f)
    }

    @Test
    fun largeTextBeginsAtTheBreakpoint() {
        assertTrue(!Accessibility.isLargeText(1f))
        assertTrue(!Accessibility.isLargeText(1.29f))
        assertTrue(Accessibility.isLargeText(1.3f))
        assertTrue(Accessibility.isLargeText(2f))
    }

    @Test
    fun aCapsuleGrowsWithItsTextRatherThanClippingIt() {
        // the bug: a capsule fixed at 44 dp with text drawn into it
        val atOne = Accessibility.capsuleHeightFor(44f, lineHeightSp = 22f, scale = 1f)
        val atTwo = Accessibility.capsuleHeightFor(44f, lineHeightSp = 22f, scale = 2f)
        assertEquals("at 100 % the base height holds", 44f, atOne, 0.01f)
        assertTrue("at 200 % it must grow, was $atTwo", atTwo > 44f)
        // the text is 44 dp tall at double scale plus padding, so 64 is the right answer —
        // asserting 88 was asserting that the capsule doubles for no reason
        assertTrue("and must contain the text, was $atTwo", atTwo >= 44f + 20f)
    }

    @Test
    fun aCapsuleNeverShrinksBelowItsBase() {
        // a small scale must not produce a capsule smaller than the design
        assertEquals(44f, Accessibility.capsuleHeightFor(44f, lineHeightSp = 22f, scale = 0.5f), 0.01f)
    }

    @Test
    fun aCapsuleWidensForALargerClock() {
        val atOne = Accessibility.capsuleWidthFor(120f, clockWidthAtBaseDp = 88f, scale = 1f)
        val atTwo = Accessibility.capsuleWidthFor(120f, clockWidthAtBaseDp = 88f, scale = 2f)
        assertEquals(120f, atOne, 0.01f)
        assertTrue("the clock doubles, so the capsule must widen", atTwo > 120f)
    }

    @Test
    fun aRowStacksWhenItNoLongerFits() {
        assertTrue(!Accessibility.shouldStackRow(300f, 360f, 1f))
        assertTrue(Accessibility.shouldStackRow(300f, 360f, 2f))
    }

    @Test
    fun aSingleLineLabelWrapsRatherThanTruncating() {
        // truncating the text someone enlarged to read is the worst response to them
        // enlarging it
        assertEquals(1, Accessibility.maxLinesFor(1, 1f))
        assertTrue("at large text it must be allowed to wrap", Accessibility.maxLinesFor(1, 1.5f) >= 2)
        assertTrue(Accessibility.maxLinesFor(2, 1.6f) > 2)
    }

    // ---- contrast ----------------------------------------------------------------------

    @Test
    fun smallTextNeedsAAAndLargeTextNeedsAA_LARGE() {
        assertEquals(ContrastAudit.AA_NORMAL, Accessibility.requiredContrast(14f), 0.01)
        assertEquals(ContrastAudit.AA_LARGE, Accessibility.requiredContrast(20f), 0.01)
        assertEquals(ContrastAudit.AA_LARGE, Accessibility.requiredContrast(15f, bold = true), 0.01)
    }

    @Test
    fun aBoldLabelAtFifteenCountsAsLarge() {
        // the WCAG large-text rule is 14 pt bold, which is exactly this boundary
        assertEquals(
            Accessibility.requiredContrast(15f, bold = false),
            ContrastAudit.AA_NORMAL,
            0.01
        )
        assertTrue(Accessibility.requiredContrast(15f, bold = true) < Accessibility.requiredContrast(15f))
    }

    @Test
    fun contrastIsCheckedAgainstTheThreshold() {
        assertTrue(Accessibility.meetsContrast(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 14f))
        // #888888 on black is 5.9:1, which *passes* AA — it is the pair everyone assumes
        // fails. The one that actually fails at body size is #6A6A6A, at 4.0:1.
        assertTrue(Accessibility.meetsContrast(0xFF888888.toInt(), 0xFF000000.toInt(), 14f))
        assertTrue(!Accessibility.meetsContrast(0xFF6A6A6A.toInt(), 0xFF000000.toInt(), 14f))
    }

    @Test
    fun glassDemandsMoreThanASolidSurface() {
        // a pane's colour depends on what is behind it, so text on it must clear the worst
        // case rather than the intended one
        assertTrue("glass needs a margin", Accessibility.glassContrastMargin() > 1.0)
    }

    @Test
    fun textOnGlassIsSafeOverEveryBackdrop() {
        val white = 0xFFFFFFFF.toInt()
        // dark panes only
        assertTrue(
            Accessibility.meetsContrastOnGlass(
                white,
                listOf(0xFF0A0A0C.toInt(), 0xFF14141A.toInt(), 0xFF1E1E26.toInt()),
                14f
            )
        )
        // the same white over a light pane is not safe
        assertTrue(
            !Accessibility.meetsContrastOnGlass(white, listOf(0xFFF0F0F0.toInt()), 14f)
        )
    }

    @Test
    fun highContrastRaisesTheRequirementToAAA() {
        val plain = Accessibility.Settings()
        val high = Accessibility.Settings(highContrast = true)
        assertTrue(
            "high contrast must demand more",
            high.requiredContrast(14f) >= plain.requiredContrast(14f)
        )
        assertEquals(ContrastAudit.AAA_NORMAL, high.requiredContrast(14f), 0.01)
    }

    // ---- motion ------------------------------------------------------------------------

    @Test
    fun reducedMotionStillCompletesTheAnimation() {
        // the motion is not removed, it just has no perceptible start or stop
        val curve = Accessibility.reducedCurve()
        assertEquals(0f, curve(0f), 0.001f)
        assertEquals(1f, curve(1f), 0.001f)
        assertEquals(0.5f, curve(0.5f), 0.01f)
    }

    @Test
    fun reducedTravelKeepsTheInformationButNotTheDistance() {
        val full = 400f
        val reduced = Accessibility.reducedTravel(full)
        assertTrue("it must move", reduced > 0f)
        assertTrue("but far less, was $reduced", reduced < full * 0.15f)
    }

    @Test
    fun decorationIsTheFirstThingToGo() {
        assertTrue(Accessibility.allowsDecorativeMotion(reducedMotion = false, batterySaver = false))
        assertTrue(!Accessibility.allowsDecorativeMotion(reducedMotion = true, batterySaver = false))
        assertTrue(!Accessibility.allowsDecorativeMotion(reducedMotion = false, batterySaver = true))
    }

    @Test
    fun theReducedCurveHasNoVisibleStartOrStop() {
        val curve = Accessibility.reducedCurve()
        assertTrue("start must be imperceptible", curve(0.01f) < 0.002f)
        assertTrue("end must be imperceptible", 1f - curve(0.99f) < 0.002f)
    }

    // ---- announcements -----------------------------------------------------------------

    @Test
    fun anEmptyAnnouncementIsRejected() {
        var threw = false
        try {
            Accessibility.Announcement("   ")
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun assertiveAnnouncementsGoFirst() {
        val ordered = Accessibility.orderAnnouncements(
            listOf(
                Accessibility.Announcement("battery low"),
                Accessibility.Announcement("timer finished", Urgency.ASSERTIVE, "timer")
            )
        )
        assertEquals("timer finished", ordered.first().text)
    }

    @Test
    fun silentAnnouncementsAreDropped() {
        val ordered = Accessibility.orderAnnouncements(
            listOf(Accessibility.Announcement("visual only", Urgency.NONE, "v"))
        )
        assertTrue(ordered.isEmpty())
    }

    @Test
    fun repeatedAnnouncementsAreSuppressed() {
        // announcing the same thing every frame is the classic screen-reader failure
        val said = setOf("timer")
        val ordered = Accessibility.orderAnnouncements(
            listOf(
                Accessibility.Announcement("10 seconds left", Urgency.POLITE, "timer"),
                Accessibility.Announcement("battery low", Urgency.POLITE, "battery")
            ),
            alreadySaid = said
        )
        assertEquals(1, ordered.size)
        assertEquals("battery low", ordered.first().text)
    }

    @Test
    fun duplicatesWithinOneFrameAreCollapsed() {
        val ordered = Accessibility.orderAnnouncements(
            listOf(
                Accessibility.Announcement("battery low", key = "b"),
                Accessibility.Announcement("battery low", key = "b")
            )
        )
        assertEquals(1, ordered.size)
    }

    @Test
    fun aCountdownDoesNotTickEverySecond() {
        // a timer that announces every second is a timer nobody can use
        assertTrue(!Accessibility.shouldAnnounceCountdown(300))
        assertTrue(!Accessibility.shouldAnnounceCountdown(120))
        assertTrue(Accessibility.shouldAnnounceCountdown(10))
        assertTrue(Accessibility.shouldAnnounceCountdown(1))
        assertTrue(Accessibility.shouldAnnounceCountdown(0))
    }

    @Test
    fun aCountdownSpeaksBothLanguages() {
        val en = Accessibility.countdownAnnouncement(5, Language.ENGLISH)
        val fa = Accessibility.countdownAnnouncement(5, Language.PERSIAN)
        assertTrue(en.contains("5"))
        assertTrue(fa.contains("۵").not() && fa.contains("5"))
        assertTrue("they must differ", en != fa)
    }

    @Test
    fun afinishedTimerSaysSo() {
        assertTrue(Accessibility.countdownAnnouncement(0).lowercase().contains("finish"))
        assertTrue(Accessibility.countdownAnnouncement(0, Language.PERSIAN).contains("تمام"))
    }

    // ---- targets -----------------------------------------------------------------------

    @Test
    fun theMinimumTargetIsThePlatformOne() {
        assertEquals(48, Accessibility.MIN_TARGET_DP)
    }

    @Test
    fun targetsNeedSeparation() {
        assertTrue(Accessibility.targetsAreSeparated(8f))
        assertTrue(!Accessibility.targetsAreSeparated(3f))
    }

    @Test
    fun aSmallControlIsEnlargedInvisibly() {
        assertEquals(48f, Accessibility.effectiveTargetSize(24f), 0.01f)
        assertEquals(48f, Accessibility.effectiveTargetSize(48f), 0.01f)
        assertTrue("a large control keeps its size", Accessibility.effectiveTargetSize(64f) >= 64f)
    }

    @Test
    fun aHitSlopExtendsTheTarget() {
        val with = Accessibility.effectiveTargetSize(40f, hitSlopDp = 8f)
        assertTrue(with >= 48f)
    }

    @Test
    fun theComfortReachExcludesTheTopOfAScreen() {
        // a phone held in one hand reaches the bottom two thirds
        assertTrue(Accessibility.isWithinComfortReachable(yFromTopDp = 700f, screenHeightDp = 800f))
        assertTrue(!Accessibility.isWithinComfortReachable(yFromTopDp = 80f, screenHeightDp = 800f))
        assertTrue(!Accessibility.isWithinComfortReachable(100f, 0f))
    }

    // ---- the settings object -----------------------------------------------------------

    @Test
    fun settingsStartAtTheDefaults() {
        val s = Accessibility.Settings()
        assertEquals(1f, s.scale, 0.001f)
        assertTrue(!s.largeText)
        assertTrue(s.decorativeMotionAllowed)
        assertEquals(1f, s.hapticScale(), 0.001f)
    }

    @Test
    fun everySettingIsActuallyRead() {
        // the failure mode this object exists to prevent: a settings field threaded through
        // five composables and read by none of them, which is what happened to reducedMotion
        val reduced = Accessibility.Settings(reducedMotion = true)
        assertTrue("reducedMotion must reach motion", !reduced.decorativeMotionAllowed)

        val large = Accessibility.Settings(textScale = 1.8f)
        assertTrue("textScale must reach layout", large.largeText)

        val noHaptics = Accessibility.Settings(hapticsEnabled = false)
        assertEquals("hapticsEnabled must reach haptics", 0f, noHaptics.hapticScale(), 0.001f)

        val gentle = Accessibility.Settings(reduceHaptics = true)
        assertTrue("reduceHaptics must reach haptics", gentle.hapticScale() < 1f)

        val contrast = Accessibility.Settings(highContrast = true)
        assertTrue("highContrast must reach contrast", contrast.requiredContrast(14f) > 4.5)
    }

    @Test
    fun aClampedScaleIsWhatLayoutsSee() {
        val wild = Accessibility.Settings(textScale = 9f)
        assertEquals(Accessibility.MAX_SCALE, wild.scale, 0.001f)
    }

    @Test
    fun spacingGrowsMoreSlowlyThanText() {
        // at double text a container that doubled its padding too would fit nothing
        val atOne = Accessibility.scaleSpacing(16f, 1f)
        val atTwo = Accessibility.scaleSpacing(16f, 2f)
        assertEquals(16f, atOne, 0.01f)
        assertTrue("spacing must grow", atTwo > 16f)
        assertTrue("but not double, was $atTwo", atTwo < 32f)
    }

    @Test
    fun scaledSpacingIsWhole() {
        assertEquals(16, Accessibility.scaledSpacingWholeDp(16f, 1f))
        assertTrue(Accessibility.scaledSpacingWholeDp(16f, 1.7f) > 16)
    }

    // ---- descriptions ------------------------------------------------------------------

    @Test
    fun anAdequateDescriptionIsRequired() {
        assertTrue(Accessibility.isAdequateDescription("Show notifications"))
        assertTrue(!Accessibility.isAdequateDescription(null))
        assertTrue(!Accessibility.isAdequateDescription(""))
        assertTrue(!Accessibility.isAdequateDescription("x"))
    }

    @Test
    fun placeholderDescriptionsAreRejected() {
        // the four ways an icon button ends up unlabelled
        for (bad in listOf("icon", "Button", "IMAGE", "chevron.png", "arrow.svg")) {
            assertTrue("'$bad' must be rejected", !Accessibility.isAdequateDescription(bad))
        }
    }

    @Test
    fun anIconButtonsDescriptionCarriesItsState() {
        assertEquals("Mute", Accessibility.iconButtonDescription("Mute"))
        assertEquals("Mute, on", Accessibility.iconButtonDescription("Mute", "on"))
    }

    // ---- direction ---------------------------------------------------------------------

    @Test
    fun persianIsRightToLeft() {
        assertTrue(Accessibility.isRightToLeft(Language.PERSIAN))
        assertTrue(!Accessibility.isRightToLeft(Language.ENGLISH))
    }

    @Test
    fun onlyDirectionalIconsMirror() {
        // a clock must not mirror; an arrow must
        assertTrue(Accessibility.shouldMirrorIcon(isDirectional = true, Language.PERSIAN))
        assertTrue(!Accessibility.shouldMirrorIcon(isDirectional = true, Language.ENGLISH))
        assertTrue(!Accessibility.shouldMirrorIcon(isDirectional = false, Language.PERSIAN))
    }
}
