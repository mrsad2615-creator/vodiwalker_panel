package ir.hadaf.domain

import com.google.common.truth.Truth.assertThat
import ir.hadaf.domain.assessment.AssessmentEngine
import ir.hadaf.domain.assessment.AssessmentPoint
import ir.hadaf.domain.assessment.ChangeDirection
import ir.hadaf.domain.model.SessionKind
import org.junit.Test

/** Tests for the baseline, retention, and comparison rules. */
class AssessmentEngineTest {

    private fun point(
        value: Double,
        difficulty: Int = 2,
        samples: Int = 20,
        kind: SessionKind = SessionKind.TRAINING,
        alternate: Boolean = false,
        metric: String = "accuracy",
    ) = AssessmentPoint(
        exerciseId = "vision.search",
        kind = kind,
        metricId = metric,
        value = value,
        sampleCount = samples,
        difficulty = difficulty,
        recordedAtEpochMillis = 1_000L,
        alternateSet = alternate,
    )

    @Test
    fun `a large improvement is reported as improved`() {
        val result = AssessmentEngine.compare(point(60.0), point(80.0))
        assertThat(result.direction).isEqualTo(ChangeDirection.IMPROVED)
        assertThat(result.meaningful).isTrue()
        assertThat(result.absoluteChange).isWithin(1e-6).of(20.0)
    }

    @Test
    fun `a small change is reported as unchanged`() {
        val result = AssessmentEngine.compare(point(80.0), point(82.0))
        assertThat(result.direction).isEqualTo(ChangeDirection.UNCHANGED)
        assertThat(result.meaningful).isFalse()
    }

    @Test
    fun `a change across difficulty levels is not comparable`() {
        val result = AssessmentEngine.compare(point(70.0, difficulty = 2), point(90.0, difficulty = 3))
        assertThat(result.direction).isEqualTo(ChangeDirection.NOT_COMPARABLE)
        assertThat(result.explanationEn).contains("difficulty")
    }

    @Test
    fun `too few trials are not comparable`() {
        val result = AssessmentEngine.compare(point(70.0, samples = 4), point(90.0))
        assertThat(result.direction).isEqualTo(ChangeDirection.NOT_COMPARABLE)
    }

    @Test
    fun `lower is better for a response time`() {
        val result = AssessmentEngine.compare(
            point(900.0, metric = "median_rt"),
            point(700.0, metric = "median_rt"),
        )
        assertThat(result.direction).isEqualTo(ChangeDirection.IMPROVED)
    }

    @Test
    fun `a worse response time is reported as declined`() {
        val result = AssessmentEngine.compare(
            point(700.0, metric = "median_rt"),
            point(900.0, metric = "median_rt"),
        )
        assertThat(result.direction).isEqualTo(ChangeDirection.DECLINED)
    }

    @Test
    fun `different metrics are never compared`() {
        val result = AssessmentEngine.compare(
            point(70.0, metric = "accuracy"),
            point(70.0, metric = "median_rt"),
        )
        assertThat(result.direction).isEqualTo(ChangeDirection.NOT_COMPARABLE)
    }

    @Test
    fun `a retention check with the same set warns about practice`() {
        val warning = AssessmentEngine.practiceEffectWarning(
            point(60.0, kind = SessionKind.BASELINE),
            point(80.0, kind = SessionKind.RETENTION),
        )
        assertThat(warning).isNotNull()
        assertThat(warning!!).contains("memory for the items")
    }

    @Test
    fun `an alternate set removes the practice warning`() {
        val warning = AssessmentEngine.practiceEffectWarning(
            point(60.0, kind = SessionKind.BASELINE),
            point(80.0, kind = SessionKind.RETENTION, alternate = true),
        )
        assertThat(warning).isNull()
    }
}
