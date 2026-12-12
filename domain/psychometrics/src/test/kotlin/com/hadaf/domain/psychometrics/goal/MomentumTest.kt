package com.hadaf.domain.psychometrics.goal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Momentum is the only layer that can damage the instrument, so its two hard rules are tests:
 * practice pays nothing, and the size of the win never changes the size of the reward.
 */
class MomentumTest {

    @Test
    fun practiceIsWorthNothingByDefinition() {
        assertEquals(0, Momentum.awardFor(scored = false, atFrontier = true, clearedStage = true, clearedStageNumber = 6))
        assertEquals(0, Momentum.awardFor(scored = false, atFrontier = false, clearedStage = false, clearedStageNumber = null))
    }

    @Test
    fun theFrontierRunIsWorthMoreThanAReplay() {
        val frontier = Momentum.awardFor(scored = true, atFrontier = true, clearedStage = false, clearedStageNumber = null)
        val replay = Momentum.awardFor(scored = true, atFrontier = false, clearedStage = false, clearedStageNumber = null)
        assertTrue(frontier > replay)
        assertEquals(Momentum.XP_SCORED_SESSION, replay)
    }

    @Test
    fun aGatePaysItsOwnBonusAndNothingElseDoes() {
        val gate = Momentum.awardFor(scored = true, atFrontier = true, clearedStage = true, clearedStageNumber = 6)
        val step = Momentum.awardFor(scored = true, atFrontier = true, clearedStage = true, clearedStageNumber = 7)
        assertEquals(gate - step, Momentum.XP_GATE_CLEAR)
    }

    @Test
    fun xpDoesNotDependOnHowWellTheRunWent() {
        // There is no accuracy parameter in the signature at all: the type system is the guarantee.
        val a = Momentum.awardFor(scored = true, atFrontier = true, clearedStage = true, clearedStageNumber = 3)
        val b = Momentum.awardFor(scored = true, atFrontier = true, clearedStage = true, clearedStageNumber = 3)
        assertEquals(a, b)
    }

    @Test
    fun badgesAreDerivedFromCountsAndNeverAwardedTwice() {
        val badges = Momentum.badges(scoredSessions = 11, clearedStagesMax = 6, gatesCleared = 1, weeksOnPlan = 1)
        assertEquals(badges.distinct(), badges)
        assertTrue(badges.contains(Momentum.Badge.FIRST_SCORED_SESSION))
        assertTrue(badges.contains(Momentum.Badge.TEN_SCORED_SESSIONS))
        assertTrue(badges.contains(Momentum.Badge.FIRST_GATE))
        assertTrue(badges.contains(Momentum.Badge.ONE_PHASE_COMPLETE))
        assertFalse(badges.contains(Momentum.Badge.FULL_PATH))
        assertFalse(badges.contains(Momentum.Badge.HALF_THE_PATH))
    }

    @Test
    fun aNewUserHasOnlyTheFirstSessionBadge() {
        val badges = Momentum.badges(scoredSessions = 1, clearedStagesMax = 1, gatesCleared = 0, weeksOnPlan = 0)
        assertEquals(listOf(Momentum.Badge.FIRST_SCORED_SESSION, Momentum.Badge.FIRST_CLEAR), badges)
    }

    @Test
    fun theLeagueStaysSilentUntilThereIsHistory() {
        val league = Momentum.personalLeague(thisWeekXp = 300, previousWeeksXp = listOf(200, 210))
        assertEquals(Momentum.LeagueBand.BASELINE, league.band)
        assertFalse(league.isComparable)
    }

    @Test
    fun theLeagueComparesAgainstTheMedianNotTheBestWeek() {
        val league = Momentum.personalLeague(thisWeekXp = 150, previousWeeksXp = listOf(100, 120, 900))
        assertEquals(120, league.medianXp)
        assertEquals(Momentum.LeagueBand.STRONG, league.band)
        assertTrue(league.isComparable)
    }

    @Test
    fun aQuietWeekIsReportedAsQuietNotAsFailure() {
        val league = Momentum.personalLeague(thisWeekXp = 40, previousWeeksXp = listOf(200, 220, 240))
        assertEquals(Momentum.LeagueBand.QUIET, league.band)
    }

    @Test
    fun aRecordWeekIsNamedAsOne() {
        val league = Momentum.personalLeague(thisWeekXp = 400, previousWeeksXp = listOf(100, 150, 200))
        assertEquals(Momentum.LeagueBand.RECORD, league.band)
    }

    @Test
    fun levelsAreLinearAndStartAtOne() {
        assertEquals(1, Momentum.levelFor(0).index)
        assertEquals(1, Momentum.levelFor(Momentum.XP_PER_LEVEL - 1).index)
        assertEquals(2, Momentum.levelFor(Momentum.XP_PER_LEVEL).index)
        assertEquals(0, Momentum.levelFor(Momentum.XP_PER_LEVEL).intoLevelXp)
        assertEquals(Momentum.XP_PER_LEVEL, Momentum.levelFor(-50).remainingXp)
    }

    @Test
    fun theLedgerGroupsIntoIsoWeeks() {
        // 2026-12-01 is a Tuesday (epoch day 20_788); the previous Monday is 20_787.
        val awards = listOf(
            20_787L to 20,
            20_788L to 30,
            20_780L to 20, // the week before
            20_774L to 50  // two weeks before
        )
        val weeks = Momentum.weeklyTotals(awards)
        // Keys are the Monday of each ISO week, computed by the engine rather than typed here: a test
        // that hard-codes a calendar is a test of my arithmetic, not of the code's.
        assertEquals(50, weeks[GoalEngine.weekStart(20_787L)])
        assertEquals(20, weeks[GoalEngine.weekStart(20_780L)])
        assertEquals(50, weeks[GoalEngine.weekStart(20_774L)])
        assertEquals(3, weeks.size)
    }

    @Test
    fun thisWeekIsSeparatedFromTheHistoryNewestFirst() {
        val awards = listOf(
            20_788L to 20,
            20_780L to 20,
            20_774L to 50
        )
        val (thisWeek, history) = Momentum.thisWeekAndHistory(awards, 20_788L)
        assertEquals(20, thisWeek)
        assertEquals(listOf(20, 50), history)
    }

    @Test
    fun aQuietWeekIsAbsentRatherThanZero() {
        val weeks = Momentum.weeklyTotals(listOf(20_760L to 20))
        assertFalse(weeks.containsKey(20_787L))
    }
}
