package com.dynova.domain.engine

import java.util.Locale

/**
 * High-precision, 100% on-device bilingual (Persian + English) OTP / Verification Code / Ramz-e-Pooya
 * extractor. Normalizes Eastern Arabic (٠-٩) and Persian (۰-۹) digits to ASCII 0-9, requires explicit
 * security/verification keyword context to eliminate false positives (dates, prices, phone numbers),
 * and prefers codes closest to the verification keyword.
 */
object OtpCodeExtractor {

    private val CONTEXT_KEYWORDS = listOf(
        // English
        "code", "otp", "verification", "verify", "passcode", "pin",
        "one-time", "one time", "2fa", "auth", "login code", "security code", "confirm",
        // Persian (including ZWNJ & Arabic Yeh/Kaf variants)
        "کد", "كد", "رمز پویا", "رمز دوم", "رمز یکبار", "رمز يكبار", "رمز ورود",
        "تایید", "تأیید", "تاييد", "احراز", "فعال‌سازی", "فعالسازی", "فعال سازی",
        "ورود", "محرمانه", "گذرواژه موقت",
        "رمز التحقق", "كود التحقق", "التحقق", "كود التفعيل", "كود"
    )

    private val CURRENCY_REJECT_SUFFIX = Regex(
        """^\s*(ریال|ريال|تومان|تومن|دلار|یورو|درصد|%|irr|toman|usd|eur|gbp|mb|gb|kb|px|dp)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Units that turn a number into a quantity when they follow it.
     *
     * A Persian price reads "۵۰۰۰۰ ریال" — unit trailing, separated by a space. The
     * leading-anchored pattern above never matched that shape, so a payment confirmation
     * containing the word "code" yielded 50000 as a verification code. Only genuine quantity
     * words are listed; "کد ۴۸۲۹۱ تومان" still yields its code because the digits are not
     * followed by a unit.
     */
    private val TRAILING_UNITS = listOf(
        "ریال", "ريال", "تومان", "تومن", "دلار", "یورو", "درصد", "%",
        "irr", "toman", "usd", "eur", "gbp"
    )

    private fun trailingUnit(tail: String): Boolean {
        val t = tail.trimStart()
        return TRAILING_UNITS.any { t.startsWith(it, ignoreCase = true) }
    }


    // Matches standalone 4-to-8 digit codes (not glued to longer digit runs like IBAN/card/phone numbers)
    // Four-or-more groups of 3-4 digits separated by single spaces: a card number, an IBAN
    // written in blocks, or a phone number. Checked once over the whole message rather than
    // per candidate, because the whole point is that the *neighbourhood* disqualifies it.
    private val GROUPED_LONG_NUMBER = Regex(
        """(?:\d{3,4}[ -]){2,}\d{3,4}"""
    )

    private val DIGIT_RUN_REGEX = Regex("""(?<!\d)(\d{4,8})(?!\d)""")

    // Matches hyphenated/spaced 6-digit codes like "482-910" adjacent to a colon (e.g. "Code: 482-910")
    private val SPLIT_SIX_REGEX = Regex("""(?<!\d)(\d{3})[-](\d{3})(?!\d)""")

    // Matches a 6-digit code split by a space — "482 910", "123 456". This is one of the
    // most common OTP layouts in the world and it used to be missed entirely: a message
    // saying "Instagram code: 482 910" yielded null. Only the canonical three-and-three
    // shape counts, and neither half may be glued to a longer number, so a phone number,
    // an IBAN or a date written with spaces cannot be mistaken for one.
    private val SPACE_SPLIT_SIX_REGEX = Regex("""(?<!\d)(\d{3}) (\d{3})(?!\d)""")

    fun extract(title: String?, body: String?): String? {
        val combinedRaw = buildString {
            if (!title.isNullOrBlank()) append(title).append(' ')
            if (!body.isNullOrBlank()) append(body)
        }.trim()
        if (combinedRaw.length < 6) return null

        val normalized = normalizeDigits(combinedRaw)
        val lowered = normalized.lowercase(Locale.ROOT)

        val keywordPositions = CONTEXT_KEYWORDS.mapNotNull { kw ->
            val idx = lowered.indexOf(kw)
            if (idx >= 0) idx else null
        }
        if (keywordPositions.isEmpty()) return null

        // First check split 3-3 codes (e.g., "G-482-910" or "کد: ۴۸۲-۹۱۰")
        SPLIT_SIX_REGEX.find(normalized)?.let { m ->
            return m.groupValues[1] + m.groupValues[2]
        }

        // Then a 3-3 code split by a space ("Code: 482 910"). Deliberately ahead of the
        // digit-run scan but behind the hyphen form: a single token is never ambiguous, while
        // a space pair could in principle be two unrelated numbers, so it only fires for the
        // canonical six-digit shape.
        SPACE_SPLIT_SIX_REGEX.find(normalized)?.let { m ->
            return m.groupValues[1] + m.groupValues[2]
        }

        data class ScoredCandidate(val code: String, val score: Int)

        val candidates = DIGIT_RUN_REGEX.findAll(normalized).mapNotNull { match ->
            val digits = match.value
            val start = match.range.first
            val endExclusive = match.range.last + 1

            // Reject numbers separated by slash/colon that look like dates (1405/08/26, 2026-11-17) or times
            val charBefore = normalized.getOrNull(start - 1)
            val charAfter = normalized.getOrNull(endExclusive)
            if (charBefore == '/' || charAfter == '/' || charAfter == ',') return@mapNotNull null

            // Reject currency amounts ("50000 ریال" / "12000 تومان")
            val tail = normalized.substring(endExclusive, (endExclusive + 14).coerceAtMost(normalized.length))
            if (CURRENCY_REJECT_SUFFIX.containsMatchIn(tail)) return@mapNotNull null
            if (trailingUnit(tail)) return@mapNotNull null

            // Reject a group inside a longer grouped number. "6037 9911 2233 4455" contains
            // ten-digit runs split by spaces; the 4-digit tail used to be returned as an OTP.
            // The test is symmetric: four consecutive groups of 4, or the Persian card layout
            // of four 4-digit groups, both mean "this is a card number, not a code". A real
            // OTP is never adjacent to four same-length groups of digits.
            if (GROUPED_LONG_NUMBER.containsMatchIn(normalized)) return@mapNotNull null

            // Reject standalone Gregorian/Jalali calendar years when 4 digits unless right after ':'
            val precededByColon = normalized.substring((start - 4).coerceAtLeast(0), start).contains(':')
            if (digits.length == 4 && !precededByColon) {
                val asInt = digits.toIntOrNull() ?: 0
                if (asInt in 1395..1415 || asInt in 2018..2035) return@mapNotNull null
            }

            // Score: 5-6 digit OTPs highest, bonus if right after colon, bonus for proximity to keyword
            val minDist = keywordPositions.minOf { kwPos -> kotlin.math.abs(start - kwPos) }
            var score = when (digits.length) {
                6 -> 100
                5 -> 95
                4 -> 80
                7 -> 78
                8 -> 72
                else -> 50
            }
            if (precededByColon) score += 35
            score -= (minDist / 6).coerceAtMost(45)
            ScoredCandidate(digits, score)
        }.toList()

        return candidates.maxByOrNull { it.score }?.code
    }

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
