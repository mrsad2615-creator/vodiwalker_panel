package ir.hadaf.labs.type

import ir.hadaf.core.text.TextNormalizer

/**
 * The live state of a typing session.
 *
 * The timer starts at the first keystroke, not when the screen opens. A user who reads the text
 * first must not be charged for that time: otherwise a careful reader looks slower.
 *
 * The class is not a Compose state holder. The ViewModel owns one instance and copies the fields it
 * needs into immutable UI state on every change.
 */
class TypingSession(
    val target: String,
    val language: TypingLanguage,
    private val pauseThresholdMicros: Long = 4_000_000L,
) {
    private val keystrokes = mutableListOf<Keystroke>()
    private var originMicros: Long = -1L
    private var lastEventMicros: Long = -1L
    private var accumulatedPauseMicros: Long = 0L
    private var pausedAtMicros: Long = -1L

    /** Appends a keystroke. [nowMicros] comes from the session engine's monotonic clock. */
    fun record(char: Char?, nowMicros: Long, isDeletion: Boolean = false) {
        require(nowMicros >= 0L) { "nowMicros must not be negative" }
        if (originMicros < 0L) originMicros = nowMicros
        if (lastEventMicros < 0L) lastEventMicros = nowMicros

        // A gap longer than the threshold is a pause, not slow typing. It is removed from the
        // active time so that a phone call during a session does not destroy the speed value.
        val gap = nowMicros - lastEventMicros
        if (gap > pauseThresholdMicros) accumulatedPauseMicros += gap

        keystrokes += Keystroke(char = char, atMicros = nowMicros - originMicros, isDeletion = isDeletion)
        lastEventMicros = nowMicros
    }

    fun onPauseStart(nowMicros: Long) {
        if (pausedAtMicros < 0L) pausedAtMicros = nowMicros
    }

    fun onPauseEnd(nowMicros: Long) {
        if (pausedAtMicros >= 0L) {
            accumulatedPauseMicros += (nowMicros - pausedAtMicros).coerceAtLeast(0L)
            pausedAtMicros = -1L
            lastEventMicros = nowMicros
        }
    }

    val started: Boolean get() = originMicros >= 0L
    val keystrokeCount: Int get() = keystrokes.size

    /** Builds the submission for analysis. [typedText] is the final text of the field. */
    fun submission(typedText: String, nowMicros: Long): TypingSubmission {
        val active = if (originMicros < 0L) 0L else nowMicros - originMicros
        return TypingSubmission(
            typedText = typedText,
            keystrokes = keystrokes.toList(),
            activeMicros = active.coerceAtLeast(0L),
            pausesMicros = accumulatedPauseMicros,
        )
    }

    /** True when the typed text matches the target exactly after normalization. */
    fun isTargetReached(typedText: String): Boolean =
        TextNormalizer.typingEquals(typedText, target)
}

/**
 * The two typing languages. The metric set does not change; only the content and the word
 * segmentation change. Persian and English values are never compared with each other, because a
 * Persian word contains more characters at the same word-level speed.
 */
enum class TypingLanguage(val id: String, val displayNameEn: String, val displayNameFa: String) {
    PERSIAN("fa", "Persian", "فارسی"),
    ENGLISH("en", "English", "انگلیسی"),
    ;

    companion object {
        fun fromId(id: String): TypingLanguage? = entries.firstOrNull { it.id == id }
    }
}
