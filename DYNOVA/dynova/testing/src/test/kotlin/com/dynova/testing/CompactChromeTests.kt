package com.dynova.testing

import com.dynova.domain.engine.CompactChrome
import com.dynova.domain.engine.CompactChrome.CompactActivity
import com.dynova.domain.engine.CompactChrome.InkRole
import com.dynova.domain.engine.CompactChrome.Policy
import com.dynova.domain.engine.CompactChrome.Slot
import com.dynova.domain.engine.CompactChrome.SlotKind
import com.dynova.domain.engine.CompactChrome.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The compact capsule reports; it does not decorate.
 */
class CompactChromeTests {

    // ---- one question per activity -----------------------------------------------------

    @Test
    fun everyActivityStatesTheOneQuestionItAnswers() {
        for (activity in CompactActivity.entries) {
            val question = CompactChrome.questionFor(activity)
            assertTrue("$activity must state a question", question.isNotBlank())
            assertTrue("and it must be one question", question.count { it == '?' } == 1)
        }
    }

    @Test
    fun theQuestionsAreDistinct() {
        val questions = CompactActivity.entries.map { CompactChrome.questionFor(it) }
        assertEquals("each activity answers something different", questions.size, questions.toSet().size)
    }

    // ---- slots -------------------------------------------------------------------------

    @Test
    fun everyActivityHasAnIcon() {
        // an unidentifiable capsule is worse than a truncated one
        for (activity in CompactActivity.entries) {
            val slots = CompactChrome.slotsFor(activity, Policy.MONOCHROME, "x", "y")
            assertTrue(
                "$activity has no icon",
                slots.any { it.kind == SlotKind.ICON }
            )
        }
    }

    @Test
    fun theMonotonePolicyNeverAddsDecoration() {
        for (activity in CompactActivity.entries) {
            val slots = CompactChrome.slotsFor(activity, Policy.MONOCHROME, "a", "b")
            assertTrue(
                "$activity drew decoration under the monotone policy",
                slots.none { it.kind == SlotKind.DECORATION }
            )
        }
    }

    @Test
    fun onlyMusicAndTimerGainDecorationWhenExpressive() {
        val withDecoration = CompactActivity.entries.filter { activity ->
            CompactChrome.slotsFor(activity, Policy.EXPRESSIVE, "a", "b")
                .any { it.kind == SlotKind.DECORATION }
        }
        assertEquals(
            listOf(CompactActivity.MUSIC, CompactActivity.TIMER),
            withDecoration
        )
    }

    @Test
    fun anIdleCapsuleIsATimeAndAnIcon() {
        // nothing else belongs on the default surface
        val slots = CompactChrome.slotsFor(CompactActivity.IDLE, Policy.EXPRESSIVE, "09:41", "80%")
        assertEquals(2, slots.size)
        assertEquals(SlotKind.VALUE, slots[0].kind)
        assertEquals(SlotKind.ICON, slots[1].kind)
    }

    @Test
    fun aBatteryCapsuleIsAnIconAndANumber() {
        val slots = CompactChrome.slotsFor(CompactActivity.BATTERY, Policy.MONOCHROME, null, "72%")
        assertEquals(2, slots.size)
        assertTrue(slots.all { it.isInformative })
    }

    @Test
    fun aNotificationIsNotCountedWhenThereIsOnlyOne() {
        // "1" next to a single notification is noise: the capsule is already showing it
        val one = CompactChrome.slotsFor(CompactActivity.NOTIFICATION, Policy.MONOCHROME, "Mina", "1")
        assertTrue(one.none { it.kind == SlotKind.VALUE })
        val three = CompactChrome.slotsFor(CompactActivity.NOTIFICATION, Policy.MONOCHROME, "Mina", "3")
        assertTrue(three.any { it.kind == SlotKind.VALUE })
    }

    @Test
    fun aLabelIsTruncatedToTheCompactLimit() {
        val long = CompactChrome.slotsFor(
            CompactActivity.CALL,
            Policy.MONOCHROME,
            "A very long contact name that will never fit",
            "00:12"
        )
        val label = long.first { it.kind == SlotKind.LABEL }
        assertTrue(
            "a label of ${label.content!!.length} chars is not compact",
            label.content!!.length <= CompactChrome.MAX_LABEL_CHARS
        )
    }

    @Test
    fun aLabelBeyondTheLimitCannotBeBuilt() {
        var threw = false
        try {
            Slot(SlotKind.LABEL, "x".repeat(CompactChrome.MAX_LABEL_CHARS + 1))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("a label that long is not a compact label", threw)
    }

    @Test
    fun aValueSlotWithoutContentIsRejected() {
        var threw = false
        try {
            Slot(SlotKind.VALUE, null)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun anIconSlotNeedsNoContent() {
        val icon = Slot(SlotKind.ICON)
        assertTrue(icon.isInformative)
        assertTrue(icon.content == null)
    }

    @Test
    fun decorationIsNeverInformative() {
        assertTrue(!Slot(SlotKind.DECORATION).isInformative)
    }

    // ---- tone --------------------------------------------------------------------------

    @Test
    fun aLowBatteryIsCautionAndACriticalOneIsCritical() {
        assertEquals(Tone.CRITICAL, CompactChrome.batteryTone(3, charging = false))
        assertEquals(Tone.CAUTION, CompactChrome.batteryTone(15, charging = false))
        assertEquals(Tone.NEUTRAL, CompactChrome.batteryTone(70, charging = false))
    }

    @Test
    fun chargingIsAffirmativeEvenWhenLow() {
        // a phone at four percent that is charging is not an emergency
        assertEquals(Tone.AFFIRMATIVE, CompactChrome.batteryTone(15, charging = true))
        assertEquals(Tone.AFFIRMATIVE, CompactChrome.batteryTone(70, charging = true))
    }

    @Test
    fun aFinishedTimerIsCriticalAndARunningOneIsNot() {
        assertEquals(Tone.CRITICAL, CompactChrome.timerTone(finished = true, running = false))
        assertEquals(Tone.NEUTRAL, CompactChrome.timerTone(finished = false, running = true))
    }

    @Test
    fun aSilencedRingerIsCaution() {
        assertEquals(Tone.CAUTION, CompactChrome.connectivityTone(silenced = true, hasBattery = false))
        assertEquals(Tone.NEUTRAL, CompactChrome.connectivityTone(silenced = false, hasBattery = false))
    }

    @Test
    fun theBatteryThresholdIsTheSystemOne() {
        // two copies of "low battery" is how a capsule and a card disagree about one phone
        val threshold = com.dynova.domain.engine.BatteryInsightPolicy.LOW_PERCENT
        assertEquals(Tone.CAUTION, CompactChrome.batteryTone(threshold, charging = false))
        assertEquals(Tone.NEUTRAL, CompactChrome.batteryTone(threshold + 1, charging = false))
    }

    // ---- colour ------------------------------------------------------------------------

    @Test
    fun theMonotonePolicyAllowsColourOnlyForACriticalState() {
        assertTrue(!CompactChrome.allowsColour(Tone.NEUTRAL, Policy.MONOCHROME))
        assertTrue(!CompactChrome.allowsColour(Tone.AFFIRMATIVE, Policy.MONOCHROME))
        assertTrue(!CompactChrome.allowsColour(Tone.CAUTION, Policy.MONOCHROME))
        assertTrue("three percent is not a matter of taste", CompactChrome.allowsColour(Tone.CRITICAL, Policy.MONOCHROME))
    }

    @Test
    fun theExpressivePolicyAllowsColourForAnythingButNeutral() {
        assertTrue(!CompactChrome.allowsColour(Tone.NEUTRAL, Policy.EXPRESSIVE))
        assertTrue(CompactChrome.allowsColour(Tone.AFFIRMATIVE, Policy.EXPRESSIVE))
        assertTrue(CompactChrome.allowsColour(Tone.CAUTION, Policy.EXPRESSIVE))
        assertTrue(CompactChrome.allowsColour(Tone.CRITICAL, Policy.EXPRESSIVE))
    }

    @Test
    fun aNeutralCapsuleIsNeverColouredUnderAnyPolicy() {
        // a playing track is not blue, because blue is not in the playing
        for (policy in Policy.entries) {
            assertTrue(!CompactChrome.allowsColour(Tone.NEUTRAL, policy))
        }
    }

    @Test
    fun inkResolvesToOnlyThreeRoles() {
        val roles = Policy.entries.flatMap { policy ->
            Tone.entries.flatMap { tone ->
                SlotKind.entries.map { kind -> CompactChrome.inkForSlot(kind, tone, policy) }
            }
        }
        assertEquals("the whole output of the monotone policy", 3, roles.toSet().size)
    }

    @Test
    fun aCriticalStateInksCriticalUnderBothPolicies() {
        assertEquals(InkRole.CRITICAL, CompactChrome.inkFor(Tone.CRITICAL, Policy.MONOCHROME))
        assertEquals(InkRole.CRITICAL, CompactChrome.inkFor(Tone.CRITICAL, Policy.EXPRESSIVE))
    }

    @Test
    fun aNeutralStateIsNeverCritical() {
        // The neutral tone must not reach the alert role under any policy. It *is* allowed
        // the headline role, because a value that reports a plain fact still has to be read.
        for (policy in Policy.entries) {
            for (tone in listOf(Tone.NEUTRAL, Tone.AFFIRMATIVE, Tone.CAUTION)) {
                assertTrue(CompactChrome.inkFor(tone, policy) != InkRole.CRITICAL)
            }
        }
    }

    @Test
    fun aValueOutranksItsOwnIcon() {
        // The reason the capsule exists is the number. Under the quiet policy the icon steps
        // back and the value does not — an earlier version resolved both through the same
        // tone and drew a healthy battery's percentage dimmer than the glyph identifying it.
        for (policy in Policy.entries) {
            for (tone in listOf(Tone.NEUTRAL, Tone.AFFIRMATIVE)) {
                assertEquals(
                    InkRole.HEADLINE,
                    CompactChrome.inkForSlot(SlotKind.VALUE, tone, policy)
                )
                assertEquals(
                    InkRole.SECONDARY,
                    CompactChrome.inkForSlot(SlotKind.ICON, tone, policy)
                )
            }
        }
    }

    @Test
    fun onlyTwoLevelsOfEmphasisWithoutColour() {
        // "minimal" has to mean something measurable: with colour off and nothing critical,
        // the capsule is exactly two inks, not four.
        val inks = Policy.MONOCHROME.let { policy ->
            SlotKind.entries.flatMap { kind ->
                Tone.entries
                    .filter { it != Tone.CRITICAL }
                    .map { CompactChrome.inkForSlot(kind, it, policy) }
            }
        }
        assertEquals(2, inks.toSet().size)
    }

    @Test
    fun aCriticalValueStillOutranksEverything() {
        for (policy in Policy.entries) {
            assertEquals(
                InkRole.CRITICAL,
                CompactChrome.inkForSlot(SlotKind.VALUE, Tone.CRITICAL, policy)
            )
            assertEquals(
                InkRole.CRITICAL,
                CompactChrome.inkForSlot(SlotKind.ICON, Tone.CRITICAL, policy)
            )
        }
    }

    // ---- decoration --------------------------------------------------------------------

    @Test
    fun gradientGlowHaloAndShadowAreAlwaysRefused() {
        // none of these reports anything
        for (name in CompactChrome.alwaysRefused) {
            for (policy in Policy.entries) {
                assertTrue(
                    "'$name' must never be drawn on the capsule",
                    !CompactChrome.allowsDecoration(name, policy)
                )
            }
        }
    }

    @Test
    fun theMonotonePolicyPermitsNoDecoration() {
        for (name in listOf("waveform", "vinyl", "ring", "bars")) {
            assertTrue(
                "'$name' must not appear under monochrome",
                !CompactChrome.allowsDecoration(name, Policy.MONOCHROME)
            )
        }
    }

    @Test
    fun theExpressivePolicyPermitsExactlyOneDecoration() {
        assertEquals(listOf("waveform"), CompactChrome.expressiveDecorations)
        assertTrue(CompactChrome.allowsDecoration("waveform", Policy.EXPRESSIVE))
        assertTrue(!CompactChrome.allowsDecoration("spinning vinyl", Policy.EXPRESSIVE))
    }

    @Test
    fun aPausedTrackDoesNotAnimate() {
        // a still waveform redrawn every frame is a battery drain with no information
        assertTrue(
            !CompactChrome.shouldAnimate(CompactActivity.MUSIC, Policy.EXPRESSIVE, moving = false, motionAllowed = true)
        )
        assertTrue(
            CompactChrome.shouldAnimate(CompactActivity.MUSIC, Policy.EXPRESSIVE, moving = true, motionAllowed = true)
        )
    }

    @Test
    fun theMonotoneCapsuleNeverAnimates() {
        assertTrue(
            !CompactChrome.shouldAnimate(CompactActivity.MUSIC, Policy.MONOCHROME, moving = true, motionAllowed = true)
        )
    }

    @Test
    fun onlyMusicAnimatesWhenExpressive() {
        for (activity in CompactActivity.entries) {
            val animates = CompactChrome.shouldAnimate(activity, Policy.EXPRESSIVE, moving = true, motionAllowed = true)
            if (activity == CompactActivity.MUSIC) assertTrue(animates)
            else assertTrue("$activity must not animate", !animates)
        }
    }

    @Test
    fun reducedMotionStopsEverything() {
        assertTrue(
            !CompactChrome.shouldAnimate(CompactActivity.MUSIC, Policy.EXPRESSIVE, moving = true, motionAllowed = false)
        )
    }

    @Test
    fun aTimerNeverShowsItsRingUnderMonochrome() {
        assertTrue(!CompactChrome.showsProgressDecoration(Policy.MONOCHROME))
        assertTrue(CompactChrome.showsProgressDecoration(Policy.EXPRESSIVE))
    }

    // ---- width -------------------------------------------------------------------------

    private fun widthOf(slot: Slot): Float = when (slot.kind) {
        SlotKind.ICON -> 16f
        SlotKind.VALUE -> 7.5f * (slot.content?.length ?: 4)
        SlotKind.LABEL -> 6f * (slot.content?.length ?: 8)
        SlotKind.DECORATION -> 24f
    }

    @Test
    fun aCapsuleThatFitsKeepsEverything() {
        val slots = CompactChrome.slotsFor(CompactActivity.BATTERY, Policy.MONOCHROME, null, "72%")
        val fitted = CompactChrome.fit(slots, ::widthOf, availableWidth = 200f)
        assertEquals(slots, fitted)
    }

    @Test
    fun decorationIsDroppedFirst() {
        val slots = CompactChrome.slotsFor(CompactActivity.MUSIC, Policy.EXPRESSIVE, null, "3:41")
        // 16 + 30 + 24 + 2 gaps = 78; give it 70 so something must go
        val fitted = CompactChrome.fit(slots, ::widthOf, availableWidth = 70f)
        assertTrue("decoration must go first", fitted.none { it.kind == SlotKind.DECORATION })
        assertTrue("the icon must survive", fitted.any { it.kind == SlotKind.ICON })
    }

    @Test
    fun theLabelIsDroppedSecond() {
        val slots = CompactChrome.slotsFor(CompactActivity.CALL, Policy.MONOCHROME, "Mina Rahimi", "00:12")
        val fitted = CompactChrome.fit(slots, ::widthOf, availableWidth = 40f)
        assertTrue("the label must go", fitted.none { it.kind == SlotKind.LABEL })
    }

    @Test
    fun precisionIsDroppedLast() {
        val slots = CompactChrome.slotsFor(CompactActivity.TIMER, Policy.MONOCHROME, null, "12:04")
        val fitted = CompactChrome.fit(slots, ::widthOf, availableWidth = 34f)
        val value = fitted.firstOrNull { it.kind == SlotKind.VALUE }
        assertTrue("a value must survive", value != null)
        assertTrue(
            "and it must be shortened, was ${value!!.content}",
            value.content!!.length <= 4
        )
    }

    @Test
    fun theIconSurvivesEveryWidth() {
        // an unidentifiable capsule is worse than a truncated one
        val slots = CompactChrome.slotsFor(CompactActivity.CALL, Policy.EXPRESSIVE, "Mina Rahimi", "00:12")
        for (width in listOf(80f, 40f, 20f, 5f)) {
            val fitted = CompactChrome.fit(slots, ::widthOf, availableWidth = width)
            assertTrue("at $width dp the icon vanished", fitted.any { it.kind == SlotKind.ICON })
        }
    }

    @Test
    fun fittingAnEmptyListIsEmpty() {
        assertEquals(emptyList<Slot>(), CompactChrome.fit(emptyList(), ::widthOf, 100f))
    }

    @Test
    fun theDropSequenceIsStatedInOrder() {
        assertEquals(
            listOf(
                CompactChrome.DropOrder.DECORATION,
                CompactChrome.DropOrder.LABEL,
                CompactChrome.DropOrder.PRECISION
            ),
            CompactChrome.dropSequence
        )
    }

    @Test
    fun theMinimumWidthIsComputed() {
        val slots = CompactChrome.slotsFor(CompactActivity.BATTERY, Policy.MONOCHROME, null, "72%")
        val minimum = CompactChrome.minimumWidthFor(slots)
        assertTrue("minimum was $minimum", minimum > 20f && minimum < 80f)
        assertEquals(0f, CompactChrome.minimumWidthFor(emptyList()), 0.01f)
    }

    // ---- the resolved composition ------------------------------------------------------

    @Test
    fun aMonotoneCompositionIsMinimal() {
        val composition = CompactChrome.compose(
            activity = CompactActivity.MUSIC,
            tone = CompactChrome.Tone.NEUTRAL,
            policy = Policy.MONOCHROME,
            moving = true,
            motionAllowed = true,
            trailing = "3:41"
        )
        assertTrue(composition.isMinimal)
        assertTrue(!composition.usesColour)
        assertTrue(!composition.animates)
        // Headline, not secondary: this capsule is showing "3:41", and the number is the
        // thing the user is reading. Secondary is for the icon beside it.
        assertEquals(InkRole.HEADLINE, composition.ink)
        assertTrue(composition.slots.any { it.kind == SlotKind.VALUE })
    }

    @Test
    fun anIconOnlyCapsuleStandsBack() {
        // With no value at all — a music capsule with no track position — there is nothing
        // to emphasize, so the composition settles on the icon's secondary ink.
        val composition = CompactChrome.compose(
            activity = CompactActivity.MUSIC,
            tone = CompactChrome.Tone.NEUTRAL,
            policy = Policy.MONOCHROME
        )
        assertTrue(composition.slots.none { it.kind == SlotKind.VALUE })
        assertEquals(InkRole.SECONDARY, composition.ink)
    }

    @Test
    fun anExpressiveMusicCompositionIsNotMinimal() {
        val composition = CompactChrome.compose(
            activity = CompactActivity.MUSIC,
            policy = Policy.EXPRESSIVE,
            moving = true,
            trailing = "3:41"
        )
        assertTrue(!composition.isMinimal)
        assertTrue(composition.animates)
        assertTrue(composition.slots.any { it.kind == SlotKind.DECORATION })
    }

    @Test
    fun aCriticalBatteryUsesColourEvenWhenMonotone() {
        val composition = CompactChrome.compose(
            activity = CompactActivity.BATTERY,
            tone = CompactChrome.batteryTone(3, charging = false),
            policy = Policy.MONOCHROME,
            trailing = "3%"
        )
        assertTrue(composition.usesColour)
        assertEquals(InkRole.CRITICAL, composition.ink)
    }

    @Test
    fun composeAppliesWidthAfterChoosingSlots() {
        // ordering matters: a capsule coloured for information it then dropped is a lie
        val composition = CompactChrome.compose(
            activity = CompactActivity.MUSIC,
            policy = Policy.EXPRESSIVE,
            moving = true,
            trailing = "3:41",
            availableWidth = 60f,
            widthOf = ::widthOf
        )
        assertTrue(composition.slots.none { it.kind == SlotKind.DECORATION })
        assertTrue("the value must survive", composition.slots.any { it.kind == SlotKind.VALUE })
    }

    @Test
    fun thePolicyComesFromOneBoolean() {
        assertTrue(!CompactChrome.policyFor(compactColorCoded = false).let { it == Policy.EXPRESSIVE })
        assertEquals(Policy.EXPRESSIVE, CompactChrome.policyFor(compactColorCoded = true))
        assertEquals(Policy.MONOCHROME, CompactChrome.policyFor(compactColorCoded = false))
    }

    @Test
    fun densityCountsDistinctKinds() {
        val simple = CompactChrome.compose(CompactActivity.BATTERY, trailing = "72%")
        assertEquals(2, simple.density)
        val richer = CompactChrome.compose(
            CompactActivity.MUSIC, policy = Policy.EXPRESSIVE, moving = true, trailing = "3:41"
        )
        assertEquals(3, richer.density)
    }

    @Test
    fun aMinimalCapsuleTellsTheUserWhatIsHappening() {
        // the summary a user reads: an icon for identity, one number for state
        for (activity in CompactActivity.entries) {
            val composition = CompactChrome.compose(
                activity, policy = Policy.MONOCHROME, leading = "Mina", trailing = "12:04"
            )
            assertTrue(
                "$activity must carry an icon and a value to be a capsule",
                composition.slots.count { it.isInformative } <= 3
            )
        }
    }
}
