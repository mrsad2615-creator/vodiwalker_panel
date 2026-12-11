package com.hadaf.domain.psychometrics.content

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PersianLexicalBankTest {

    @Test
    fun everyWordIsUniqueAndCarriesItsAttributes() {
        val all = PersianLexicalBank.all()
        assertEquals(all.size, all.map { it.word }.toSet().size, "duplicate words silently bias a span list")
        assertTrue(all.all { it.syllables in 1..4 })
        assertTrue(all.all { it.word.isNotBlank() && it.category.isNotBlank() })
        assertTrue(PersianLexicalBank.concrete().size > PersianLexicalBank.abstract().size)
    }

    @Test
    fun aBalancedListIsDistinctAndMatchedOnSyllables() {
        val list = PersianLexicalBank.balancedList(6, Random(11), syllables = 2)
        assertEquals(6, list.size)
        assertTrue(list.all { it.syllables == 2 })
        assertEquals(6, list.map { it.word }.toSet().size)
        assertEquals(6, list.map { it.word.take(1) }.toSet().size, "span lists should not share initial sounds")
    }

    @Test
    fun anImpossibleConstraintFillsTheListRatherThanShorteningIt() {
        // Only a handful of one-syllable abstract nouns exist; the list must still reach its size.
        val list = PersianLexicalBank.balancedList(3, Random(3), syllables = 1, concreteness = PersianLexicalBank.Concreteness.ABSTRACT)
        assertEquals(3, list.size)
    }

    @Test
    fun samplingIsDeterministicForASeedAndVariesAcrossSeeds() {
        val first = PersianLexicalBank.balancedList(5, Random(42))
        val second = PersianLexicalBank.balancedList(5, Random(42))
        assertEquals(first.map { it.word }, second.map { it.word })
        val third = PersianLexicalBank.balancedList(5, Random(7))
        assertTrue(first.map { it.word } != third.map { it.word })
    }

    @Test
    fun pairedAssociatesNeverRepeatAWordOrShareAnInitial() {
        val pairs = PersianLexicalBank.pairedAssociates(8, Random(5))
        assertEquals(8, pairs.size)
        val words = pairs.flatMap { listOf(it.first.word, it.second.word) }
        assertEquals(words.size, words.toSet().size, "a repeated word turns recall into a free guess")
        assertTrue(pairs.all { it.first.word.take(1) != it.second.word.take(1) })
    }

    @Test
    fun nonwordsAreBuiltFromLegalSyllablesAndDifferFromRealWords() {
        val random = Random(9)
        val nonwords = List(20) { PersianLexicalBank.nonword(2, random) }
        assertTrue(nonwords.all { it.length >= 4 })
        val realWords = PersianLexicalBank.all().map { it.word }.toSet()
        assertTrue(nonwords.none { it in realWords })
    }

    @Test
    fun neighboursShareTheFirstSoundAndNeverReturnTheWordItself() {
        val neighbours = PersianLexicalBank.phonologicalNeighbours("کتاب")
        assertTrue(neighbours.isNotEmpty())
        assertTrue(neighbours.all { it.word.startsWith("ک") && it.word != "کتاب" })
    }

    @Test
    fun theProfileAndMismatchReadoutsAreHonest() {
        val a = PersianLexicalBank.balancedList(4, Random(1), syllables = 1)
        val b = PersianLexicalBank.balancedList(4, Random(2), syllables = 3)
        assertTrue(PersianLexicalBank.profile(a).contains("n=4"))
        assertEquals("empty list", PersianLexicalBank.profile(emptyList()))
        assertTrue(PersianLexicalBank.lengthMismatch(a, b) >= 1.0)
    }
}
