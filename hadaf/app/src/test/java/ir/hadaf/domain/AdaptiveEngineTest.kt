package ir.hadaf.domain

import com.google.common.truth.Truth.assertThat
import ir.hadaf.domain.adaptive.AdaptationReason
import ir.hadaf.domain.adaptive.AdaptiveContext
import ir.hadaf.domain.adaptive.AdaptiveEngine
import ir.hadaf.domain.adaptive.SessionEvidence
import org.junit.Test

/**
 * Tests for the adaptive engine.
 *
 * The engine is the part of HADAF most likely to make an unfair decision, so every rule has a test
 * that states the boundary: what raises the level, what lowers it, and what must not change it.
 */
class AdaptiveEngineTest {

    private fun evidence(
        accuracy: Double?,
        valid: Int = 20,
        excluded: Int = 1,
        completion: Double = 1.0,
        difficulty: Int = 2,
        at: Long = 1_000L,
    ) = SessionEvidence(
        exerciseId = "vision.search",
        difficulty = difficulty,
        accuracyPercent = accuracy,
        medianResponseTimeMillis = 800.0,
        validTrials = valid,
        excludedTrials = excluded,
        completionRatio = completion,
        startedAtEpochMillis = at,
    )

    private val context = AdaptiveContext(currentLevel = 2)

    @Test
    fun `two mastered sessions raise the level by one`() {
        val decision = AdaptiveEngine.decide(
            listOf(evidence(92.0, at = 2_000), evidence(90.0, at = 1_000)),
            context,
        )
        assertThat(decision.fromLevel).isEqualTo(2)
        assertThat(decision.toLevel).isEqualTo(3)
        assertThat(decision.reason).isEqualTo(AdaptationReason.RAISE_MASTERY)
        assertThat(decision.confidence.name).isEqualTo("HIGH")
    }

    @Test
    fun `speed alone never raises the level`() {
        // Accuracy is the gate. A fast session with 70 percent accuracy holds.
        val fastButWrong = evidence(70.0).copy(medianResponseTimeMillis = 180.0)
        val decision = AdaptiveEngine.decide(
            listOf(fastButWrong, fastButWrong.copy(startedAtEpochMillis = 500)),
            context,
        )
        assertThat(decision.changed).isFalse()
        assertThat(decision.reason).isEqualTo(AdaptationReason.HOLD_LEARNING)
    }

    @Test
    fun `one good session holds because the result must repeat`() {
        val decision = AdaptiveEngine.decide(
            listOf(evidence(95.0, at = 2_000), evidence(75.0, at = 1_000)),
            context,
        )
        assertThat(decision.changed).isFalse()
        assertThat(decision.ruleId).isEqualTo("R6-hold-unstable")
    }

    @Test
    fun `a clear failure lowers the level by one`() {
        val decision = AdaptiveEngine.decide(
            listOf(evidence(45.0, at = 2_000), evidence(70.0, at = 1_000)),
            context,
        )
        assertThat(decision.toLevel).isEqualTo(1)
        assertThat(decision.reason).isEqualTo(AdaptationReason.LOWER_STRUGGLE)
    }

    @Test
    fun `an interrupted session suggests rest and lowers the level`() {
        val decision = AdaptiveEngine.decide(
            listOf(
                evidence(88.0, valid = 6, excluded = 8, completion = 0.5, at = 2_000),
                evidence(80.0, at = 1_000),
            ),
            context,
        )
        assertThat(decision.reason).isEqualTo(AdaptationReason.LOWER_FATIGUE)
        assertThat(decision.restSuggested).isTrue()
    }

    @Test
    fun `one session is not enough to move`() {
        val decision = AdaptiveEngine.decide(listOf(evidence(99.0)), context)
        assertThat(decision.changed).isFalse()
        assertThat(decision.reason).isEqualTo(AdaptationReason.HOLD_INSUFFICIENT_DATA)
    }

    @Test
    fun `few valid trials block every decision`() {
        val decision = AdaptiveEngine.decide(
            listOf(evidence(99.0, valid = 4), evidence(99.0, valid = 4)),
            context,
        )
        assertThat(decision.reason).isEqualTo(AdaptationReason.HOLD_INSUFFICIENT_DATA)
    }

    @Test
    fun `the level cannot leave the allowed range`() {
        val top = AdaptiveContext(currentLevel = 10, maxLevel = 10)
        val decision = AdaptiveEngine.decide(
            listOf(evidence(99.0, difficulty = 10, at = 2_000), evidence(99.0, difficulty = 10, at = 1_000)),
            top,
        )
        assertThat(decision.toLevel).isEqualTo(10)
        assertThat(decision.reason).isEqualTo(AdaptationReason.HOLD_LEARNING)
    }

    @Test
    fun `evidence from another level is ignored`() {
        val decision = AdaptiveEngine.decide(
            listOf(evidence(99.0, difficulty = 5), evidence(99.0, difficulty = 5)),
            context,
        )
        assertThat(decision.reason).isEqualTo(AdaptationReason.HOLD_INSUFFICIENT_DATA)
    }

    @Test
    fun `every decision carries a readable explanation in both languages`() {
        val decision = AdaptiveEngine.decide(
            listOf(evidence(92.0, at = 2_000), evidence(92.0, at = 1_000)),
            context,
        )
        assertThat(decision.evidenceSummaryEn).contains("85")
        assertThat(decision.evidenceSummaryFa.length).isGreaterThan(20)
        assertThat(decision.ruleId).isNotEmpty()
    }

    @Test
    fun `missing accuracy cannot qualify a session`() {
        assertThat(AdaptiveEngine.qualifies(evidence(null))).isFalse()
    }
}
