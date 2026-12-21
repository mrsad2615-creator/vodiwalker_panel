package com.dynova.testing

import com.dynova.domain.engine.OtpCodeExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The verification-code extractor — the most dangerous function in the product.
 *
 * If this returns the wrong digits, the user reads them out to an attacker. It is also the
 * function with the most hand-written rejection rules in the codebase (currency suffixes,
 * calendar years, date separators, grouped long numbers), and it had no tests at all.
 *
 * Writing them found three real defects, all fixed:
 *
 *  1. A six-digit code split by a space — "Instagram code: 482 910", which is one of the
 *     most common OTP layouts there is — returned null. Only the hyphen form was handled.
 *  2. A trailing currency unit after a space ("Payment 50000 ریال") was not rejected,
 *     because the existing pattern was anchored to the start of the *number*, so the whole
 *     message's "code" keyword promoted a price to a verification code.
 *  3. A card number written in blocks ("6037 9911 2233 4455") leaked its last four digits
 *     as an OTP, because each block is a standalone 4-digit run.
 */
class OtpCodeExtractorTests {

    private fun extract(body: String) = OtpCodeExtractor.extract(null, body)

    // ---------------------------------------------------------------- it must find the code

    @Test
    fun aPlainEnglishCodeIsFound() {
        assertEquals("482913", extract("Your verification code is 482913"))
        assertEquals("482913", extract("Your OTP is 482913"))
        assertEquals("482913", extract("Use 482913 to verify your account"))
    }

    @Test
    fun aPersianCodeIsFound() {
        assertEquals("548219", extract("کد تایید شما: ۵۴۸۲۱۹"))
        assertEquals("548219", extract("رمز پویا: ۵۴۸۲۱۹"))
        assertEquals("482913", extract("کد ورود ۴۸۲۹۱۳"))
    }

    @Test
    fun arabicIndianDigitsAreNormalised() {
        assertEquals("548219", extract("Your code is ٥٤٨٢١٩"))
    }

    /**
     * Defect 1: the space-split six-digit form. This is how most SMS OTPs are written.
     */
    @Test
    fun aCodeSplitByASpaceIsFound() {
        assertEquals("482910", extract("Instagram code: 482 910"))
        assertEquals("123456", extract("Your code is 123 456"))
        assertEquals("482910", extract("Verification code 482 910"))
        assertEquals("204615", extract("Your OTP: 204 615"))
        assertEquals("482910", extract("کد تایید ۴۸۲ ۹۱۰"))
    }

    @Test
    fun aCodeSplitByAHyphenIsFound() {
        assertEquals("482910", extract("Code: 482-910"))
        assertEquals("482910", extract("Telegram code: 482-910"))
    }

    @Test
    fun codesOfEveryLengthInRangeAreFound() {
        assertEquals("4821", extract("Code 4821"))       // 4
        assertEquals("48291", extract("Your OTP is 48291")) // 5
        assertEquals("482913", extract("Code: 482913"))   // 6
        assertEquals("4829134", extract("Code: 4829134")) // 7
        assertEquals("48291345", extract("Code: 48291345")) // 8
    }

    @Test
    fun theCodeNearestTheKeywordWins() {
        assertEquals(
            "the token next to the word 'code' is the one",
            "482913", extract("Order 90210 shipped. Your code is 482913")
        )
    }

    // ---------------------------------------------------------------- it must NOT fire

    @Test
    fun noKeywordMeansNoCode() {
        assertNull("a bare number is not a verification code", extract("482913"))
        assertNull("nor is a number in an order", extract("Order 482 910 shipped"))
        assertNull("nor in a date", extract("See you on 1405/08/26"))
    }

    @Test
    fun aDateIsNotACode() {
        assertNull(extract("Your code expired. Visit on 1405/08/26"))
        assertNull(extract("Code sent 2026-11-17"))
    }

    @Test
    fun aCalendarYearIsNotACode() {
        assertNull("a bare Gregorian year", extract("Your code for 2026"))
        assertNull("a bare Jalali year", extract("کد سال ۱۴۰۵ نامعتبر است"))
    }

    @Test
    fun aYearAfterAColonIsStillACode() {
        assertEquals(
            "a year-shaped number right after a colon is a code the user must see",
            "2026", extract("Your code: 2026")
        )
    }

    /**
     * Defect 2: a trailing currency unit separated by a space.
     */
    @Test
    fun aPriceIsNotACode() {
        assertNull(extract("Payment 50000 ریال failed code"))
        assertNull(extract("Payment 50000 تومان for your code"))
        assertNull(extract("Your code costs 12000 toman"))
        assertNull("leading unit is already handled", extract("Code 50000 ریال"))
        assertNull(extract("Your code uses 20 درصد discount"))
    }

    @Test
    fun aCodeThatHappensToBeFollowedByAUnitIsStillRejected() {
        // careful: "48291" here really is followed by a unit, so treating it as a price is
        // the right call — this documents the deliberate trade-off
        assertNull(extract("کد ۴۸۲۹۱ تومان"))
    }

    /**
     * Defect 3: a card number in blocks.
     */
    @Test
    fun aCardNumberIsNotACode() {
        assertNull(extract("Your card 6037 9911 2233 4455 code"))
        assertNull(extract("Card 6037-9911-2233-4455 expired, get a new code"))
        assertNull(extract("IBAN IR12 0170 0000 0012 3456 7890 code"))
    }

    @Test
    fun aPhoneNumberIsNotACode() {
        assertNull(extract("Call me on 0912 345 6789 about the code"))
    }

    @Test
    fun aNumberGluedToALongerRunIsNotACode() {
        assertNull("a 12-digit IBAN is not a 4-8 digit code", extract("Code 123456789012"))
    }

    @Test
    fun aShortMessageIsNotScanned() {
        assertNull(extract("4829"))
        assertNull(extract(""))
        assertNull(OtpCodeExtractor.extract(null, null))
        assertNull(OtpCodeExtractor.extract("", ""))
    }

    // ---------------------------------------------------------------- title + body

    @Test
    fun theCodeMayLiveInTheTitle() {
        assertEquals(
            "a code in the title is found just as well as one in the body",
            "482913", OtpCodeExtractor.extract("Code 482913", null)
        )
    }

    @Test
    fun titleAndBodyAreScannedTogether() {
        assertEquals(
            "482913",
            OtpCodeExtractor.extract("Verification", "Your code is 482913")
        )
    }

    // ---------------------------------------------------------------- normalisation

    @Test
    fun persianDigitsNormalise() {
        assertEquals("0123456789", OtpCodeExtractor.normalizeDigits("۰۱۲۳۴۵۶۷۸۹"))
    }

    @Test
    fun easternArabicDigitsNormalise() {
        assertEquals("0123456789", OtpCodeExtractor.normalizeDigits("٠١٢٣٤٥٦٧٨٩"))
    }

    @Test
    fun otherTextIsLeftAlone() {
        assertEquals("Code: 123 ABC", OtpCodeExtractor.normalizeDigits("Code: 123 ABC"))
    }
}
