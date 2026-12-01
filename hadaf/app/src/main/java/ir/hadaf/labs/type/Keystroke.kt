package ir.hadaf.labs.type

/**
 * One key event from the typing surface.
 *
 * HADAF records the events that its own text field produces. It never reads keystrokes from other
 * applications, and it never uses an accessibility service to observe the keyboard. The events
 * below are produced by the composition layer inside the HADAF typing screen.
 */
data class Keystroke(
    /** The character inserted, or null for a deletion. */
    val char: Char?,
    /** Microseconds since the typing session origin. The origin is monotonic. */
    val atMicros: Long,
    /** True when the event removed one character to the left. */
    val isDeletion: Boolean = false,
    /** True when the event inserted a composed sequence such as an autocorrect replacement. */
    val isComposition: Boolean = false,
) {
    init {
        require(atMicros >= 0L) { "atMicros must not be negative" }
        require(isDeletion != (char != null)) {
            "a keystroke is either an insertion with a character or a deletion without one"
        }
    }
}

/** The text field state at the moment the user finished. */
data class TypingSubmission(
    val typedText: String,
    val keystrokes: List<Keystroke>,
    val activeMicros: Long,
    val pausesMicros: Long,
) {
    init {
        require(typedText.length >= 0) { "typedText must not be null" }
        require(activeMicros >= 0L) { "activeMicros must not be negative" }
        require(pausesMicros >= 0L) { "pausesMicros must not be negative" }
    }

    /** The time the user actually spent typing, with pauses removed. */
    val effectiveMicros: Long get() = (activeMicros - pausesMicros).coerceAtLeast(0L)
}
