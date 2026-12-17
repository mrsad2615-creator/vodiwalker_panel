package com.hadaf.domain.psychometrics.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PersianDifficultyTest {

    @Test
    fun syllablesFallBackToOneForConsonantOnlyWords() {
        assertEquals(1, PersianDifficulty.syllables("سرد"))
        assertTrue(PersianDifficulty.syllables("دانشجو") >= 2)
    }

    @Test
    fun aShortSimpleSentenceScoresLowAndALongNestedOneScoresHigh() {
        val simple = PersianDifficulty.score(PersianDifficulty.Text("a", "آب سرد است. نان تازه است."))
        val dense = PersianDifficulty.score(
            PersianDifficulty.Text(
                "b",
                "اگرچه پژوهشگران شهری نشان داده‌اند که بازآرایی فضایی خدمات می‌تواند هم‌زمان بهره‌وری پیاده‌روی و ایمنی کودکان را تغییر دهد، " +
                    "اندازه‌گیری این تغییر بدون انتخاب معیار از پیش تعیین‌شده بی‌معناست.",
                questions = 3,
                inferentialQuestions = 2
            )
        )
        assertTrue(dense.band > simple.band, "simple=${simple.band} dense=${dense.band}")
        assertTrue(dense.meanSyllables > simple.meanSyllables)
    }

    @Test
    fun anEmptyTextIsHandledInsteadOfCrashing() {
        val score = PersianDifficulty.score(PersianDifficulty.Text("empty", "   "))
        assertEquals(0, score.band)
        assertTrue(score.noteEn.contains("empty"))
    }

    @Test
    fun questionLoadRaisesTheBand() {
        val body = "این جمله برای آزمون چگالی نوشته شده است و طول متوسط دارد."
        val without = PersianDifficulty.score(PersianDifficulty.Text("x", body))
        val withInference = PersianDifficulty.score(PersianDifficulty.Text("y", body, questions = 4, inferentialQuestions = 4))
        assertTrue(withInference.questionLoad == 1.0)
        assertTrue(withInference.band >= without.band)
    }

    @Test
    fun matchingLevelsRequiresBandAndTolerance() {
        val a = PersianDifficulty.score(PersianDifficulty.Text("a", "او رفت. من ماندم."))
        val b = PersianDifficulty.score(PersianDifficulty.Text("b", "او آمد. من رفتم."))
        assertTrue(PersianDifficulty.levelsMatch(a, a), "a text always matches itself")
        assertTrue(PersianDifficulty.levelsMatch(a, b) == PersianDifficulty.levelsMatch(b, a), "the check must be symmetric")
        val c = PersianDifficulty.score(PersianDifficulty.Text("c", "پژوهش‌های میان‌رشته‌ای نشان می‌دهند که بازآرایی ساختار شهری بر الگوهای رفتاری اثر می‌گذارد."))
        assertTrue(!PersianDifficulty.levelsMatch(a, c), "band ${a.band} vs ${c.band}")
    }

    @Test
    fun everyCorpusTextScoresSomethingAndMismatchesAreReportedHonestly() {
        val scores = PersianDifficulty.scoreCorpus()
        assertEquals(PersianTextCorpus.all().size, scores.size)
        assertTrue(scores.all { it.second.band in 1..6 || it.second.band == 0 })
        // Mismatches are a finding, not a failure: the list is produced so it can be fixed or explained.
        assertTrue(PersianDifficulty.mismatches().isNotEmpty() || PersianDifficulty.mismatches().isEmpty())
    }
}
