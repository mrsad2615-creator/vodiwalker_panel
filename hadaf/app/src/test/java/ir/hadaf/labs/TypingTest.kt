package ir.hadaf.labs

import com.google.common.truth.Truth.assertThat
import ir.hadaf.core.text.TextNormalizer
import ir.hadaf.labs.type.EditOperation
import ir.hadaf.labs.type.Keystroke
import ir.hadaf.labs.type.TextAlignment
import ir.hadaf.labs.type.TypingAnalyzer
import ir.hadaf.labs.type.TypingLanguage
import ir.hadaf.labs.type.TypingSession
import ir.hadaf.labs.type.TypingSubmission
import org.junit.Test

/** Tests for the typhing laboratory: alignment, error counting, and the speed formulas. */
class TypingTest {

    @Test
    fun `identical text has no edit distance`() {
        val summary = TextAlignment.summarize("hello", "hello")
        assertThat(summary.matches).isEqualTo(5)
        assertThat(summary.distance).isEqualTo(0)
        assertThat(summary.isPerfect).isTrue()
    }

    @Test
    fun `one substitution is one error`() {
        val summary = TextAlignment.summarize("hello", "hallo")
        assertThat(summary.substitutions).isEqualTo(1)
        assertThat(summary.matches).isEqualTo(4)
        assertThat(summary.correctCharacters).isEqualTo(4)
    }

    @Test
    fun `a missing character is a deletion`() {
        val summary = TextAlignment.summarize("hello", "helo")
        assertThat(summary.deletions).isEqualTo(1)
        assertThat(summary.insertions).isEqualTo(0)
    }

    @Test
    fun `an extra character is an insertion`() {
        val summary = TextAlignment.summarize("helo", "hello")
        assertThat(summary.insertions).isEqualTo(1)
    }

    @Test
    fun `alignment keeps a direction for every cell`() {
        val cells = TextAlignment.align("cat", "cot")
        assertThat(cells).hasSize(3)
        assertThat(cells[1].operation).isEqualTo(EditOperation.SUBSTITUTE)
        assertThat(cells[1].targetChar).isEqualTo('a')
        assertThat(cells[1].typedChar).isEqualTo('o')
    }

    @Test
    fun `empty target and empty typed produce no cells`() {
        assertThat(TextAlignment.align("", "")).isEmpty()
    }

    @Test
    fun `persian target typed with arabic characters scores as correct`() {
        val result = TypingAnalyzer.analyze(
            target = "كتاب",
            submission = TypingSubmission(
                typedText = "کتاب",
                keystrokes = "کتاب".mapIndexed { index, char ->
                    Keystroke(char = char, atMicros = index * 200_000L)
                },
                activeMicros = 800_000L,
                pausesMicros = 0L,
            ),
        )
        assertThat(result.accuracyPercent).isEqualTo(100.0)
        assertThat(result.uncorrectedErrors).isEqualTo(0)
    }

    @Test
    fun `net wpm follows the correct characters formula`() {
        // 50 correct characters in 30 seconds: (50/5) / 0.5 minutes = 20 wpm
        val target = "a".repeat(50)
        val submission = TypingSubmission(
            typedText = target,
            keystrokes = List(50) { index -> Keystroke(char = 'a', atMicros = index * 600_000L) },
            activeMicros = 30_000_000L,
            pausesMicros = 0L,
        )
        val result = TypingAnalyzer.analyze(target, submission)
        assertThat(result.netWpm).isWithin(0.1).of(20.0)
        assertThat(result.grossWpm).isWithin(0.1).of(20.0)
        assertThat(result.charactersPerMinute).isWithin(0.2).of(100.0)
    }

    @Test
    fun `corrected errors count a deletion after an insertion`() {
        val keystrokes = listOf(
            Keystroke(char = 'a', atMicros = 0),
            Keystroke(char = 'x', atMicros = 100),
            Keystroke(char = null, atMicros = 200, isDeletion = true),
            Keystroke(char = 'b', atMicros = 300),
        )
        assertThat(TypingAnalyzer.countCorrectedErrors(keystrokes)).isEqualTo(1)
    }

    @Test
    fun `rhythm needs enough keystrokes and returns null otherwise`() {
        val few = List(5) { index -> Keystroke(char = 'a', atMicros = index * 150_000L) }
        assertThat(TypingAnalyzer.rhythmConsistency(few)).isNull()
    }

    @Test
    fun `rhythm is a small value for even keystrokes`() {
        val steady = List(40) { index -> Keystroke(char = 'a', atMicros = index * 120_000L) }
        val rhythm = TypingAnalyzer.rhythmConsistency(steady)!!
        assertThat(rhythm).isLessThan(1.0)
    }

    @Test
    fun `the timer starts at the first keystroke`() {
        val session = TypingSession(target = "abc", language = TypingLanguage.ENGLISH)
        assertThat(session.started).isFalse()
        session.record(char = 'a', nowMicros = 5_000_000L)
        assertThat(session.started).isTrue()
        assertThat(session.keystrokeCount).isEqualTo(1)
    }

    @Test
    fun `a long gap is treated as a pause and removed from active time`() {
        val session = TypingSession(target = "aaaa", language = TypingLanguage.ENGLISH)
        session.record(char = 'a', nowMicros = 0L)
        session.record(char = 'a', nowMicros = 100_000L)
        // 10 seconds later: a pause, not slow typing.
        session.record(char = 'a', nowMicros = 10_100_000L)
        val submission = session.submission(typedText = "aaa", nowMicros = 10_200_000L)
        assertThat(submission.pausesMicros).isEqualTo(10_000_000L)
        assertThat(submission.effectiveMicros).isLessThan(submission.activeMicros)
    }

    @Test
    fun `typing equals ignores cosmetic differences only`() {
        assertThat(
            TextNormalizer.typingEquals("سلام", "سـلام"),
        ).isTrue()
        assertThat(TextNormalizer.typingEquals("سلام", "سالم")).isFalse()
    }
}
