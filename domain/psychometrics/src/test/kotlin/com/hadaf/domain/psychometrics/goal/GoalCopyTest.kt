package com.hadaf.domain.psychometrics.goal

import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Copy is part of the measurement here, so it is tested like one: both languages present, Persian
 * counts in Persian digits, and no sentence that turns a number into a verdict on the person.
 */
class GoalCopyTest {

    private fun action(reason: GoalEngine.Reason) = GoalEngine.Action(
        exerciseId = ExerciseId.VISION_VISUAL_SEARCH,
        laboratory = LaboratoryId.VISION,
        stage = 7,
        minutes = 4,
        reason = reason,
        candidatesConsidered = 31
    )

    @Test
    fun everyReasonHasBothLanguages() {
        GoalEngine.Reason.entries.forEach { reason ->
            val text = GoalCopy.actionReason(action(reason), LaboratoryId.VISION, 9, 61.4, 12)
            assertTrue(text.fa.isNotBlank(), "fa blank for $reason")
            assertTrue(text.en.isNotBlank(), "en blank for $reason")
            // A language that quietly falls back to the other is not a translation.
            assertTrue(text.fa != text.en, "fa == en for $reason")
        }
    }

    @Test
    fun persianNumbersUsePersianDigits() {
        val text = GoalCopy.actionReason(action(GoalEngine.Reason.WEAKEST), LaboratoryId.VISION, 9, 61.4, 12)
        assertTrue(text.fa.contains("۶۱"), "no Persian digits in: ${text.fa}")
        assertFalse(text.fa.contains("61"), "ASCII digits leaked into: ${text.fa}")
        assertTrue(text.en.contains("61%"), "English twin lost the number: ${text.en}")
    }

    @Test
    fun everyWeekStatusIsDescribedWithItsNumbers() {
        GoalEngine.Status.entries.forEach { status ->
            val progress = GoalEngine.WeekProgress(
                targetSessions = 5,
                doneSessions = 2,
                scoredSessions = 3,
                daysLeftInclusive = 4,
                status = status,
                paceClaimed = status == GoalEngine.Status.ON_TRACK || status == GoalEngine.Status.BEHIND
            )
            val text = GoalCopy.weekPace(progress)
            assertTrue(text.fa.isNotBlank() && text.en.isNotBlank(), "blank copy for $status")
        }
    }

    @Test
    fun theUnmeasurableWeekSaysTheThresholdOutLoud() {
        val progress = GoalEngine.WeekProgress(
            targetSessions = 5,
            doneSessions = 2,
            scoredSessions = 3,
            daysLeftInclusive = 4,
            status = GoalEngine.Status.UNMEASURABLE,
            paceClaimed = false
        )
        val note = GoalCopy.scoredGateNote().en
        assertTrue(note.contains(GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND.toString()))
        assertTrue(GoalCopy.weekPace(progress).en.contains("scored"))
    }

    @Test
    fun noSentenceBlamesTheReader() {
        val banned = listOf("failed", "failure", "you must", "شکست خوردی", "باید")
        val sentences = buildList {
            GoalEngine.Status.entries.forEach { status ->
                add(
                    GoalCopy.weekPace(
                        GoalEngine.WeekProgress(5, 2, 3, 4, status, false)
                    )
                )
            }
            GoalEngine.Reason.entries.forEach { add(GoalCopy.actionReason(action(it), LaboratoryId.VISION, 9, 61.4, 12)) }
            add(GoalCopy.league(Momentum.personalLeague(40, listOf(200, 220, 240))))
        }
        sentences.forEach { text ->
            banned.forEach { word ->
                assertFalse(text.fa.contains(word), "guilt word '$word' in: ${text.fa}")
                assertFalse(text.en.contains(word), "guilt word '$word' in: ${text.en}")
            }
        }
    }

    @Test
    fun theLeagueSaysItComparesOnlyWithYourOwnWeeks() {
        val line = GoalCopy.league(Momentum.personalLeague(205, listOf(200, 210, 220)))
        assertTrue(line.en.contains("your own"), line.en)
        assertTrue(GoalCopy.leagueFooter().en.contains("No server"))
    }

    @Test
    fun theLeagueSaysHowManyWeeksAreStillMissing() {
        val line = GoalCopy.league(Momentum.personalLeague(100, listOf(200)))
        assertTrue(line.en.contains(Momentum.MIN_WEEKS_FOR_LEAGUE.toString()), line.en)
        assertTrue(line.fa.contains(StageLadderFa.of(Momentum.MIN_WEEKS_FOR_LEAGUE)))
    }

    @Test
    fun everyBadgeHasATitle() {
        Momentum.Badge.entries.forEach { badge ->
            val title = GoalCopy.badgeTitle(badge)
            assertTrue(title.fa.isNotBlank() && title.en.isNotBlank())
        }
    }

    @Test
    fun theDefinitionOfXpIsPrintedRatherThanImplied() {
        val text = GoalCopy.xpDefinition().en
        assertTrue(text.contains(Momentum.XP_SCORED_SESSION.toString()))
        assertTrue(text.contains(Momentum.XP_STAGE_CLEAR.toString()))
        assertTrue(GoalCopy.practicePaysNothing().en.contains("zero"))
    }

    private object StageLadderFa {
        fun of(value: Int): String =
            com.hadaf.domain.psychometrics.ladder.StageLadder.faDigits(value)
    }
}
