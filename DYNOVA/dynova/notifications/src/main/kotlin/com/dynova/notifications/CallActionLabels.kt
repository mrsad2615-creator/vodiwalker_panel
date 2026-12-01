package com.dynova.notifications

import java.util.Locale

/** Conservative fallback only. Never infer a call action from arbitrary substring matches. */
object CallActionLabels {
    private fun normalize(value: String): String = value.trim().lowercase(Locale.ROOT)
        .replace(Regex("[\\u200c\\u200d\\u200e\\u200f]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim(' ', '!', '.', ':', '…')

    private val answer = setOf("answer", "answer call", "accept", "accept call", "pick up",
        "پاسخ", "پاسخ تماس", "پاسخ به تماس", "قبول", "قبول تماس", "رد على المكالمة", "الرد")
    private val end = setOf("decline", "decline call", "reject", "reject call", "hang up", "hangup",
        "end call", "end", "رد تماس", "رد کردن", "قطع", "قطع تماس", "پایان تماس", "رفض", "رفض المكالمة", "إنهاء المكالمة")
    fun isAnswer(label: String): Boolean = normalize(label) in answer
    fun isEnd(label: String): Boolean = normalize(label) in end
}
