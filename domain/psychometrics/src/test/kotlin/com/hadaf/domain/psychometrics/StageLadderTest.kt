package com.hadaf.domain.psychometrics

import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The ladder is the spine of the training product, so it is tested as arithmetic, not as UI.
 *
 * Every assertion below encodes a promise the design record makes in
 * `docs/STAGE_LADDER_36_FA.md`: 36 stages, six gates, a monotone ramp, a gate that is never
 * easier than the step before it, one-step unlocking, and a migration that cannot inflate
 * progress.
 */
class StageLadderTest {

    @Test
    fun theLadderIsThirtySixStages() {
        assertEquals(36, StageLadder.STAGE_COUNT)
        assertEquals(6, StageLadder.PHASE_COUNT)
        assertEquals(6, StageLadder.STEPS_PER_PHASE)
    }

    @Test
    fun gatesFallOnEverySixthStage() {
        val gates = (1..StageLadder.STAGE_COUNT).filter(StageLadder::isGate)
        assertEquals(listOf(6, 12, 18, 24, 30, 36), gates)
        assertEquals(6, gates.size)
    }

    @Test
    fun theVeryLastStageIsTheVerificationExam() {
        assertTrue(StageLadder.isFinalExam(36))
        assertTrue(StageLadder.isGate(StageLadder.STAGE_COUNT))
        assertFalse(StageLadder.isFinalExam(35))
    }

    @Test
    fun theAxisMovesOnEverySingleStage() {
        var previous = StageLadder.axisPercent(1)
        for (stage in 2..StageLadder.STAGE_COUNT) {
            val axis = StageLadder.axisPercent(stage)
            assertTrue(axis > previous, "axis must advance at stage $stage ($previous → $axis)")
            previous = axis
        }
        assertEquals(0, StageLadder.axisPercent(1))
        assertEquals(100, StageLadder.axisPercent(StageLadder.STAGE_COUNT))
    }

    @Test
    fun thePassBarRampsToNinetyFourAndNeverDrops() {
        val bars = (1..StageLadder.STAGE_COUNT).map(StageLadder::passBar)
        assertEquals(70, bars.first())
        assertEquals(94, bars.last())
        for (index in 1 until bars.size) {
            assertTrue(bars[index] >= bars[index - 1], "bar must not drop at stage ${index + 1}")
        }
        // the exact ramp the design record publishes
        assertEquals(
            listOf(70, 71, 71, 72, 73, 74, 74, 75, 75, 76, 77, 78, 78, 79, 79, 80, 81, 82, 82, 82,
                83, 84, 84, 86, 86, 86, 87, 88, 88, 90, 90, 90, 91, 92, 92, 94),
            bars
        )
    }

    @Test
    fun aGateIsAlwaysHarderThanTheStepThatLedToIt() {
        for (gate in listOf(6, 12, 18, 24, 30, 36)) {
            assertTrue(
                StageLadder.passBar(gate) > StageLadder.passBar(gate - 1),
                "gate $gate must sit above stage ${gate - 1}"
            )
        }
    }

    @Test
    fun theScoreBarSitsSixPointsUnderThePassBar() {
        for (stage in 1..StageLadder.STAGE_COUNT) {
            assertEquals(
                StageLadder.passBar(stage) - 6,
                StageLadder.scoreBar(stage),
                "score bar at stage $stage"
            )
        }
    }

    @Test
    fun engineLoadSpansOneToTen() {
        assertEquals(1, StageLadder.load(1))
        assertEquals(10, StageLadder.load(StageLadder.STAGE_COUNT))
        val loads = (1..StageLadder.STAGE_COUNT).map(StageLadder::load)
        for (index in 1 until loads.size) {
            assertTrue(loads[index] >= loads[index - 1], "load must not fall at stage ${index + 1}")
        }
    }

    @Test
    fun aPublishedStageHasThePublishedDials() {
        // stage 17 is the sheet the design previews show
        val dials = StageLadder.dials(17)
        assertEquals(5, dials.load)
        assertEquals(46, dials.axisPercent)
        assertEquals(81, dials.passBar)
        assertEquals(75, dials.scoreBar)
        assertFalse(dials.isGate)
    }

    @Test
    fun unlockingIsStrictlySequential() {
        assertTrue(StageLadder.isUnlocked(cleared = 0, stage = 1))
        assertFalse(StageLadder.isUnlocked(cleared = 0, stage = 2))
        assertFalse(StageLadder.isUnlocked(cleared = 0, stage = 6))

        assertTrue(StageLadder.isUnlocked(cleared = 7, stage = 7))
        assertTrue(StageLadder.isUnlocked(cleared = 7, stage = 8))
        assertFalse(StageLadder.isUnlocked(cleared = 7, stage = 9))

        // a cleared stage is always replayable, even from maintenance
        assertTrue(StageLadder.isUnlocked(cleared = 36, stage = 1))
        assertTrue(StageLadder.isMaintenance(36))
    }

    @Test
    fun theFrontierNeverRunsPastTheLastStage() {
        assertEquals(1, StageLadder.frontier(0))
        assertEquals(18, StageLadder.frontier(17))
        assertEquals(36, StageLadder.frontier(35))
        assertEquals(36, StageLadder.frontier(36))
        assertEquals(36, StageLadder.frontier(99))
    }

    @Test
    fun clearingTheFrontierAdvancesExactlyOneStage() {
        assertEquals(18, StageLadder.clearedAfterSession(cleared = 17, stage = 18, passed = true))
        assertEquals(17, StageLadder.clearedAfterSession(cleared = 17, stage = 18, passed = false))
        // replaying an older stage never moves the frontier
        assertEquals(17, StageLadder.clearedAfterSession(cleared = 17, stage = 3, passed = true))
        // the last clear stops at 36 instead of running past it
        assertEquals(36, StageLadder.clearedAfterSession(cleared = 35, stage = 36, passed = true))
    }

    @Test
    fun aLegacyStageCountIsLiftedProportionally() {
        assertEquals(0, StageLadder.migrateFromLegacyStages(0))
        assertEquals(17, StageLadder.migrateFromLegacyStages(12))
        assertEquals(10, StageLadder.migrateFromLegacyStages(7))
        assertEquals(36, StageLadder.migrateFromLegacyStages(25))
        // out of range input cannot inflate the ladder
        assertEquals(36, StageLadder.migrateFromLegacyStages(250))
        assertEquals(0, StageLadder.migrateFromLegacyStages(-5))
    }

    @Test
    fun aLegacyDifficultyRungKeepsItsPosition() {
        assertEquals(1, StageLadder.migrateFromLegacyLevel(1))
        assertEquals(17, StageLadder.migrateFromLegacyLevel(5))
        assertEquals(36, StageLadder.migrateFromLegacyLevel(10))
        assertEquals(36, StageLadder.migrateFromLegacyLevel(99))
    }

    @Test
    fun stageNamesReadLikeAPathNotLikeASetting() {
        assertEquals("بنیاد ۱", StageLadder.stageName(1, AppLanguage.FA))
        assertEquals("تثبیت ۱", StageLadder.stageName(7, AppLanguage.FA))
        assertEquals("آزمون بنیاد", StageLadder.stageName(6, AppLanguage.FA))
        assertEquals("آزمون بررسی", StageLadder.stageName(36, AppLanguage.FA))
        assertEquals("نگهداشت", StageLadder.stageName(36, AppLanguage.FA, cleared = 36))
        assertEquals("Maintenance", StageLadder.stageName(36, AppLanguage.EN, cleared = 36))
        assertEquals("Foundation gate", StageLadder.stageName(6, AppLanguage.EN))
    }

    @Test
    fun theStageFractionNeverInvertsUnderBidi() {
        assertEquals("۱۷ از ۳۶", StageLadder.stageFraction(17, AppLanguage.FA))
        assertEquals("17 / 36", StageLadder.stageFraction(17, AppLanguage.EN))
    }

    @Test
    fun everyStageExplainsItsDeltaInOneSentence() {
        for (stage in 1..StageLadder.STAGE_COUNT) {
            val fa = StageLadder.delta(stage, AppLanguage.FA)
            val en = StageLadder.delta(stage, AppLanguage.EN)
            assertTrue(fa.isNotBlank() && en.isNotBlank(), "delta at stage $stage")
            assertTrue(fa.endsWith("."), "fa delta at $stage: $fa")
            assertTrue(en.endsWith("."), "en delta at $stage: $en")
            assertTrue(fa.length < 120, "fa delta at stage $stage is not a sentence: $fa")
        }
        assertTrue(StageLadder.delta(1, AppLanguage.FA).contains("شروع"))
        assertTrue(StageLadder.delta(18, AppLanguage.FA).contains("دروازه"))
        assertTrue(StageLadder.delta(18, AppLanguage.EN).contains("gate"))
    }

    @Test
    fun noTwoNeighbouringStagesHaveIdenticalDials() {
        val seen = mutableSetOf<String>()
        for (stage in 1..StageLadder.STAGE_COUNT) {
            val dials = StageLadder.dials(stage)
            val signature = "${dials.load}/${dials.axisPercent}/${dials.passBar}"
            assertTrue(seen.add(signature), "stage $stage repeats the dials of an earlier stage ($signature)")
        }
    }

    @Test
    fun aPersistedRowIsReadWithoutInflatingProgress() {
        // a row written by the ladder wins
        assertEquals(17, StageLadder.clearedFromPersisted(17, 18, 5))
        // a row written before the ladder but after the 25-stage era
        assertEquals(17, StageLadder.clearedFromPersisted(0, 18, 5))
        // a row that only knows the retired 1-10 rung keeps its relative place
        assertEquals(16, StageLadder.clearedFromPersisted(0, 1, 5))
        // a fresh row starts at the beginning
        assertEquals(0, StageLadder.clearedFromPersisted(0, 1, 1))
        // nothing can push the count past the ladder
        assertEquals(36, StageLadder.clearedFromPersisted(99, 1, 1))
    }

    @Test
    fun walkingTheWholePathTakesThirtySixClearsAndThenHolds() {
        var cleared = 0
        for (stage in 1..StageLadder.STAGE_COUNT) {
            assertEquals(stage, StageLadder.frontier(cleared), "frontier before stage $stage")
            assertTrue(StageLadder.isUnlocked(cleared, stage), "stage $stage must be open")
            if (stage < StageLadder.STAGE_COUNT) {
                assertFalse(StageLadder.isUnlocked(cleared, stage + 1), "stage ${stage + 1} must stay shut")
            }
            cleared = StageLadder.clearedAfterSession(cleared, stage, passed = true)
            assertEquals(stage, cleared, "cleared count after stage $stage")
        }
        assertTrue(StageLadder.isMaintenance(cleared))
        // in maintenance the last stage stays open, and every cleared stage is replayable
        assertEquals(StageLadder.STAGE_COUNT, StageLadder.frontier(cleared))
        for (stage in 1..StageLadder.STAGE_COUNT) {
            assertTrue(StageLadder.isUnlocked(cleared, stage), "stage $stage must stay replayable")
        }
    }

    @Test
    fun aSingleMissStallsThePathAndDoesNotOpenTheNextStage() {
        var cleared = 0
        for (stage in 1..12) {
            val passed = stage != 12
            cleared = StageLadder.clearedAfterSession(cleared, stage, passed = passed)
        }
        // stage 12 is the second gate; missing it leaves the user standing on stage 12
        assertEquals(11, cleared)
        assertEquals(12, StageLadder.frontier(cleared))
        assertFalse(StageLadder.isUnlocked(cleared, 13))
    }

    @Test
    fun aPhaseHoldsSixStagesAndTheyAreContiguous() {
        for (phase in StageLadder.Phase.entries) {
            val range = StageLadder.stagesOfPhase(phase)
            assertEquals(6, range.count())
            assertEquals(phase, StageLadder.phaseOf(range.first))
            assertEquals(phase, StageLadder.phaseOf(range.last))
            assertTrue(StageLadder.isGate(range.last))
        }
    }

    // ── what the finish screen is allowed to offer ───────────────────────────────────────

    @Test
    fun aClearOffersTheStageItJustOpened() {
        val offer = StageLadder.advanceOffer(stage = 7, passed = true, cleared = 7)
        assertEquals(StageLadder.AdvanceAction.ADVANCE, offer.action)
        assertEquals(8, offer.nextStage)
        assertFalse(offer.isLocked)
        // And that stage is genuinely runnable: the offer cannot name a locked stage.
        assertTrue(StageLadder.isUnlocked(7, offer.runnableStage))
    }

    @Test
    fun aMissOffersTheSameStageAndSaysTheWayIsClosed() {
        val offer = StageLadder.advanceOffer(stage = 7, passed = false, cleared = 6)
        assertEquals(StageLadder.AdvanceAction.REPEAT, offer.action)
        assertEquals(7, offer.nextStage)
        assertTrue(offer.isLocked)
        assertTrue(StageLadder.isUnlocked(6, offer.runnableStage))
    }

    @Test
    fun practiceMayNotSkipAheadOfWhatWasOpen() {
        val offer = StageLadder.advanceOffer(stage = 3, passed = null, cleared = 6)
        assertEquals(StageLadder.AdvanceAction.START_OPEN, offer.action)
        // Practice on stage 3 does not hand out stage 4; the open stage is 7 and stays the offer.
        assertEquals(7, offer.nextStage)
        assertFalse(offer.isLocked)
    }

    @Test
    fun aFinishedProtocolOnlyEverOffersMaintenance() {
        val offer = StageLadder.advanceOffer(
            stage = StageLadder.STAGE_COUNT,
            passed = true,
            cleared = StageLadder.STAGE_COUNT
        )
        assertEquals(StageLadder.AdvanceAction.MAINTENANCE, offer.action)
        assertEquals(StageLadder.STAGE_COUNT, offer.nextStage)
        assertTrue(StageLadder.isMaintenance(StageLadder.STAGE_COUNT))
    }

    @Test
    fun theOfferNeverNamesAStageOutsideTheLadder() {
        for (cleared in 0..StageLadder.STAGE_COUNT + 3) {
            for (passed in listOf(true, false, null)) {
                val offer = StageLadder.advanceOffer(stage = 9, passed = passed, cleared = cleared)
                assertTrue(
                    offer.runnableStage in 1..StageLadder.STAGE_COUNT,
                    "cleared=$cleared passed=$passed gave ${offer.runnableStage}"
                )
            }
        }
    }
}
