package ir.hadaf.labs.type

/**
 * Per-character error profile across many sessions.
 *
 * The weak-key exercise uses this profile to build a practice text from the characters the user
 * actually mistypes. The profile is a simple ratio, and it is deliberately not labelled as a
 * "keyboard heat map diagnosis": a character can be hard because of the layout, the finger
 * assignment, or the word it appears in.
 */
data class KeyErrorProfile(
    val perCharacter: Map<Char, CharacterError>,
) {
    data class CharacterError(
        val attempts: Int,
        val errors: Int,
    ) {
        val errorRate: Double
            get() = if (attempts == 0) 0.0 else errors.toDouble() / attempts
    }

    /** Returns the characters with at least [minimumAttempts] attempts, worst first. */
    fun weakest(count: Int, minimumAttempts: Int = 12): List<Char> =
        perCharacter.entries
            .filter { it.value.attempts >= minimumAttempts && it.value.errors > 0 }
            .sortedByDescending { it.value.errorRate }
            .take(count)
            .map { it.key }

    val totalAttempts: Int get() = perCharacter.values.sumOf { it.attempts }
}

/**
 * Builds a [KeyErrorProfile] from alignment results.
 *
 * A substitution or a deletion counts as an error for the target character at that position. An
 * insertion is attributed to the character before it, because the extra keystroke is usually a
 * doubled letter.
 */
object WeakKeyAnalyzer {

    fun build(results: List<Pair<String, String>>): KeyErrorProfile {
        val attempts = mutableMapOf<Char, Int>()
        val errors = mutableMapOf<Char, Int>()

        for ((target, typed) in results) {
            for (cell in TextAlignment.align(target, typed)) {
                when (cell.operation) {
                    EditOperation.MATCH -> {
                        val char = cell.targetChar ?: continue
                        if (char == ' ') continue
                        attempts[char] = (attempts[char] ?: 0) + 1
                    }

                    EditOperation.SUBSTITUTE, EditOperation.DELETE -> {
                        val char = cell.targetChar ?: continue
                        if (char == ' ') continue
                        attempts[char] = (attempts[char] ?: 0) + 1
                        errors[char] = (errors[char] ?: 0) + 1
                    }

                    EditOperation.INSERT -> Unit
                }
            }
        }

        val perCharacter = attempts.map { (char, count) ->
            char to KeyErrorProfile.CharacterError(
                attempts = count,
                errors = errors[char] ?: 0,
            )
        }.toMap()
        return KeyErrorProfile(perCharacter)
    }
}
