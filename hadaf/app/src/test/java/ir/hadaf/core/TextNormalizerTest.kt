package ir.hadaf.core

import com.google.common.truth.Truth.assertThat
import ir.hadaf.core.text.TextNormalizer
import ir.hadaf.core.text.WordCount
import org.junit.Test

/**
 * Tests for Persian and English normalization.
 *
 * Each test names the rule it protects. A change to [TextNormalizer] must keep every one of these
 * green, because a normalization change silently moves every typing score in the application.
 */
class TextNormalizerTest {

    @Test
    fun `arabic yeh becomes persian yeh`() {
        val arabic = "مي\u200Cخواهم" // Arabic yeh, U+064A
        val persian = "می\u200Cخواهم"
        assertThat(TextNormalizer.normalize(arabic)).isEqualTo(persian)
    }

    @Test
    fun `arabic kaf becomes persian kaf`() {
        assertThat(TextNormalizer.normalize("كتاب")).isEqualTo("کتاب")
    }

    @Test
    fun `arabic indic digits become ascii digits`() {
        assertThat(TextNormalizer.normalize("۱۲۳456")).isEqualTo("123456")
        assertThat(TextNormalizer.normalize("٠١٢")).isEqualTo("012")
    }

    @Test
    fun `zero width non joiner survives typing comparison`() {
        val target = "می\u200Cروم"
        assertThat(TextNormalizer.typingEquals(target, target)).isTrue()
        // A user who types a space instead of a half-space made a real error.
        assertThat(TextNormalizer.typingEquals("می روم", target)).isFalse()
    }

    @Test
    fun `zero width non joiner becomes a space in content index mode`() {
        val value = TextNormalizer.normalize(
            "می\u200Cروم",
            TextNormalizer.Mode.ContentIndex,
        )
        assertThat(value).isEqualTo("می روم")
    }

    @Test
    fun `tatweel is removed`() {
        assertThat(TextNormalizer.normalize("كــتاب")).isEqualTo("کتاب")
    }

    @Test
    fun `invisible controls are removed`() {
        val withBom = "\uFEFF" + "hello" + "\u200D"
        assertThat(TextNormalizer.normalize(withBom)).isEqualTo("hello")
    }

    @Test
    fun `normalization is idempotent`() {
        val input = "كتاب‌ها  می\u200Cروم \u0640"
        val once = TextNormalizer.normalize(input)
        val twice = TextNormalizer.normalize(once)
        assertThat(twice).isEqualTo(once)
    }

    @Test
    fun `diacritics are removed only in content index mode`() {
        val withHarakat = "كِتَاب"
        assertThat(TextNormalizer.normalize(withHarakat, TextNormalizer.Mode.ContentIndex))
            .isEqualTo("کتاب")
        // In typing mode the harakat stay, because a keyboard can produce them.
        assertThat(TextNormalizer.normalize(withHarakat, TextNormalizer.Mode.TypingComparison))
            .isEqualTo("کِتَاب")
    }

    @Test
    fun `word count treats a persian half space as one word`() {
        assertThat(WordCount.tokens("می\u200Cروم به خانه")).isEqualTo(3)
    }

    @Test
    fun `standard words divides characters by five`() {
        assertThat(WordCount.standardWords("1234567890")).isEqualTo(2.0)
    }
}
