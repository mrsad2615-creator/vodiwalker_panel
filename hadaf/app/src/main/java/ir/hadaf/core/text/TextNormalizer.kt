package ir.hadaf.core.text

import java.text.Normalizer

/**
 * Text normalization for Persian and English.
 *
 * HADAF compares typed text with a target text. Persian has several code points that look the
 * same but are different characters. Without normalization, a correct keystroke can score as an
 * error. The rules below are documented in docs/MEASUREMENT_SPECIFICATION.md, section
 * "Persian text normalization", and every rule has a unit test in TextNormalizerTest.
 *
 * The normalizer has two modes:
 *
 *  - [Mode.TypingComparison] keeps the zero-width non-joiner (U+200C) because it is a real
 *    character that a Persian keyboard must produce. It removes only cosmetic differences.
 *  - [Mode.ContentIndex] also removes diacritics and collapses spaces. Use it for search and
 *    for reading content, never for typing accuracy.
 */
object TextNormalizer {

    /** Zero-width non-joiner. A half-space in Persian, and a separate character in typing. */
    const val ZWNJ: Char = '\u200C'

    /** Zero-width joiner. It must not survive into a comparison. */
    const val ZWJ: Char = '\u200D'

    /** Arabic tatweel, a purely decorative elongation. */
    const val TATWEEL: Char = '\u0640'

    /** Byte-order mark. It can appear after a paste operation. */
    const val BOM: Char = '\uFEFF'

    const val ARABIC_YEH: Char = '\u064A'
    const val ARABIC_ALEF_MAKSURA: Char = '\u0649'
    const val PERSIAN_YEH: Char = '\u06CC'
    const val ARABIC_KAF: Char = '\u0643'
    const val PERSIAN_KAF: Char = '\u06A9'
    const val PERSIAN_HEH: Char = '\u0647'
    const val ARABIC_HEH: Char = '\u06C0'

    private val arabicIndicDigits = "٠١٢٣٤٥٦٧٨٩"
    private val extendedArabicIndicDigits = "۰۱۲۳۴۵۶۷۸۹"

    private val diacriticRanges: List<IntRange> = listOf(
        0x064B..0x065F, // Arabic tanween, harakat, shadda, sukun
        0x0670..0x0670, // superscript alef
        0x06D6..0x06ED, // Quranic annotation marks
        0x0610..0x061A, // honourifics that render as diacritics
    )

    enum class Mode {
        /** For scoring typed input against a target. Preserves U+200C. */
        TypingComparison,

        /** For indexing, search, and layout measurement. Diacritics are removed. */
        ContentIndex,
    }

    /**
     * Returns the canonical form of [input] for the given [mode].
     *
     * The method is idempotent: normalizing a normalized string returns the same string.
     */
    fun normalize(input: String, mode: Mode = Mode.TypingComparison): String {
        if (input.isEmpty()) return input

        // 1. Canonical Unicode composition. This also folds presentation forms into base letters.
        var text = Normalizer.normalize(input, Normalizer.Form.NFC)

        // 2. Remove invisible control characters that a keyboard or a paste can inject.
        text = text.filter { char ->
            char != ZWJ && char != BOM && char != '\u00AD'
        }

        // 3. Map Arabic letter variants onto the Persian forms that the keyboard produces.
        text = text.map { char ->
            when (char) {
                ARABIC_YEH, ARABIC_ALEF_MAKSURA -> PERSIAN_YEH
                ARABIC_KAF -> PERSIAN_KAF
                else -> char
            }
        }.joinToString("")

        // 4. Map Arabic-Indic digits onto ASCII digits so that numbers compare equal.
        text = text.map { char ->
            val arabicIndex = arabicIndicDigits.indexOf(char)
            if (arabicIndex >= 0) ('0' + arabicIndex) else char
        }.map { char ->
            val extendedIndex = extendedArabicIndicDigits.indexOf(char)
            if (extendedIndex >= 0) ('0' + extendedIndex) else char
        }.joinToString("")

        // 5. Replace non-breaking and thin spaces with a normal space.
        text = text.replace('\u00A0', ' ').replace('\u2009', ' ').replace('\u202F', ' ')

        return when (mode) {
            Mode.TypingComparison -> {
                // Tatweel is never typed on purpose. Remove it, keep U+200C.
                text.replace(TATWEEL.toString(), "")
            }

            Mode.ContentIndex -> {
                val withoutDiacritics = text.filterNot { char ->
                    val code = char.code
                    diacriticRanges.any { it.contains(code) }
                }
                withoutDiacritics
                    .replace(TATWEEL.toString(), "")
                    .replace(ZWNJ.toString(), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
        }
    }

    /**
     * True when both strings are equal after [Mode.TypingComparison] normalization.
     */
    fun typingEquals(typed: String, target: String): Boolean =
        normalize(typed, Mode.TypingComparison) == normalize(target, Mode.TypingComparison)

    /** True when [text] contains at least one character outside the Basic Latin block. */
    fun containsNonLatin(text: String): Boolean = text.any { it.code > 0x024F }

    /** Forces left-to-right rendering for mixed strings such as version numbers inside RTL text. */
    fun isolateLtr(text: String): String = "\u2066${text}\u2069"

    /** Forces right-to-left rendering for a Persian fragment inside an English paragraph. */
    fun isolateRtl(text: String): String = "\u2067${text}\u2069"
}
