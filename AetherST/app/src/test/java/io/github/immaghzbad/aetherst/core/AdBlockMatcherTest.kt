package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockMatcherTest {
    @Test
    fun parsesHostsDomainAndAbpFormats() {
        assertEquals(AdBlockListParser.Rule("ads.example.com", false), AdBlockListParser.parseLine("0.0.0.0 ads.example.com"))
        assertEquals(AdBlockListParser.Rule("ads.example.com", false), AdBlockListParser.parseLine("127.0.0.1\tads.example.com # tracker"))
        assertEquals(AdBlockListParser.Rule("ads.example.com", false), AdBlockListParser.parseLine("ads.example.com"))
        assertEquals(AdBlockListParser.Rule("ads.example.com", false), AdBlockListParser.parseLine("||ads.example.com^"))
        assertEquals(AdBlockListParser.Rule("ads.example.com", true), AdBlockListParser.parseLine("@@||ads.example.com^"))
    }

    @Test
    fun skipsCommentsLocalNamesAndRulesThatNeedMoreThanAHostname() {
        assertNull(AdBlockListParser.parseLine("! Title: list"))
        assertNull(AdBlockListParser.parseLine("# comment"))
        assertNull(AdBlockListParser.parseLine(""))
        assertNull(AdBlockListParser.parseLine("0.0.0.0 localhost"))
        assertNull(AdBlockListParser.parseLine("||ads.example.com^\$third-party"))
        assertNull(AdBlockListParser.parseLine("||ads.example.com/banner.js"))
        assertNull(AdBlockListParser.parseLine("/ads/*"))
    }

    @Test
    fun blocksTheDomainAndEverySubdomain() {
        val matcher = AdBlockMatcher.build(listOf("doubleclick.net"))
        assertTrue(matcher.isBlocked("doubleclick.net"))
        assertTrue(matcher.isBlocked("ad.doubleclick.net"))
        assertTrue(matcher.isBlocked("A.B.DoubleClick.NET."))
        assertFalse(matcher.isBlocked("notdoubleclick.net"))
        assertFalse(matcher.isBlocked("doubleclick.net.example.org"))
    }

    @Test
    fun allowRuleOverridesBlockOnlyAtItsOwnLevelOrBelow() {
        val matcher = AdBlockMatcher.build(listOf("example.com", "@@||safe.example.com^"))
        assertTrue(matcher.isBlocked("tracker.example.com"))
        assertFalse(matcher.isBlocked("safe.example.com"))
        assertFalse(matcher.isBlocked("x.safe.example.com"))
    }

    @Test
    fun emptyOrInvalidInputIsNotBlocked() {
        assertFalse(AdBlockMatcher.EMPTY.isBlocked("ads.example.com"))
        val matcher = AdBlockMatcher.build(listOf("ads.example.com"))
        assertFalse(matcher.isBlocked(""))
        assertFalse(matcher.isBlocked(".."))
        assertFalse(matcher.isBlocked("a..b"))
    }

    @Test
    fun countsUniqueRules() {
        val matcher = AdBlockMatcher.build(listOf("0.0.0.0 a.com", "a.com", "||b.com^", "@@||c.com^"))
        assertEquals(2, matcher.blockedCount)
        assertEquals(1, matcher.allowedCount)
    }
}
