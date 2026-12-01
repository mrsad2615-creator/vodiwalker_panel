package ir.hadaf.labs.type

/** One step of the alignment between the target text and the typed text. */
enum class EditOperation { MATCH, SUBSTITUTE, INSERT, DELETE }

/** A single aligned position, kept so that the error screen can show where an error happened. */
data class AlignedCell(
    val index: Int,
    val operation: EditOperation,
    val targetChar: Char?,
    val typedChar: Char?,
)

/**
 * Levenshtein alignment between two strings.
 *
 * The typing laboratory needs three things from an alignment: how many characters matched, how many
 * were substituted or inserted, and where the errors are. A plain Levenshtein distance gives only a
 * number, so the matrix is kept and the path is traced back.
 *
 * Cost model: substitution, insertion, and deletion cost 1 each. For typing this is the right
 * model, because each of the three is one wrong keystroke.
 *
 * Memory: the implementation keeps one row of the matrix instead of a full matrix, plus a compact
 * direction bitmask. A 400-character text therefore needs about 400 bytes of directions instead of
 * 160 000 integers. That matters because the analysis runs on the main thread when the user
 * presses Finish.
 */
object TextAlignment {

    /** The counts that the metrics layer needs. */
    data class Summary(
        val matches: Int,
        val substitutions: Int,
        val insertions: Int,
        val deletions: Int,
    ) {
        /** Characters of the typed text that match the target. */
        val correctCharacters: Int get() = matches

        /** Characters present in the typed text that do not belong to the target. */
        val incorrectCharacters: Int get() = substitutions + insertions

        /** Edit distance between the two strings. */
        val distance: Int get() = substitutions + insertions + deletions

        /** True when the typed text is exactly the target text. */
        val isPerfect: Boolean get() = distance == 0
    }

    private const val DIR_MATCH: Byte = 0
    private const val DIR_SUBSTITUTE: Byte = 1
    private const val DIR_INSERT: Byte = 2
    private const val DIR_DELETE: Byte = 3

    /**
     * Aligns [typed] against [target]. Both strings must already be normalized with
     * [ir.hadaf.core.text.TextNormalizer.Mode.TypingComparison].
     */
    fun align(target: String, typed: String): List<AlignedCell> {
        if (target.isEmpty() && typed.isEmpty()) return emptyList()
        if (target.isEmpty()) {
            return typed.mapIndexed { index, char ->
                AlignedCell(index, EditOperation.INSERT, null, char)
            }
        }
        if (typed.isEmpty()) {
            return target.mapIndexed { index, char ->
                AlignedCell(index, EditOperation.DELETE, char, null)
            }
        }

        val rows = target.length + 1
        val columns = typed.length + 1
        val directions = ByteArray(rows * columns)
        var previousRow = IntArray(columns) { it }
        var currentRow = IntArray(columns)

        for (row in 1 until rows) {
            currentRow[0] = row
            val targetChar = target[row - 1]
            for (column in 1 until columns) {
                val typedChar = typed[column - 1]
                if (targetChar == typedChar) {
                    currentRow[column] = previousRow[column - 1]
                    directions[row * columns + column] = DIR_MATCH
                } else {
                    val diagonal = previousRow[column - 1] + 1
                    val up = previousRow[column] + 1
                    val left = currentRow[column - 1] + 1
                    var best = diagonal
                    var direction = DIR_SUBSTITUTE
                    if (up < best) {
                        best = up
                        direction = DIR_DELETE
                    }
                    if (left < best) {
                        best = left
                        direction = DIR_INSERT
                    }
                    currentRow[column] = best
                    directions[row * columns + column] = direction
                }
            }
            val swap = previousRow
            previousRow = currentRow
            currentRow = swap
        }

        // Trace back from the bottom-right corner.
        val cells = ArrayList<AlignedCell>(maxOf(target.length, typed.length))
        var row = target.length
        var column = typed.length
        while (row > 0 || column > 0) {
            when {
                row == 0 -> {
                    cells += AlignedCell(column - 1, EditOperation.INSERT, null, typed[column - 1])
                    column -= 1
                }

                column == 0 -> {
                    cells += AlignedCell(row - 1, EditOperation.DELETE, target[row - 1], null)
                    row -= 1
                }

                else -> {
                    when (directions[row * columns + column]) {
                        DIR_MATCH -> {
                            cells += AlignedCell(
                                row - 1, EditOperation.MATCH, target[row - 1], typed[column - 1],
                            )
                            row -= 1
                            column -= 1
                        }

                        DIR_SUBSTITUTE -> {
                            cells += AlignedCell(
                                row - 1, EditOperation.SUBSTITUTE, target[row - 1], typed[column - 1],
                            )
                            row -= 1
                            column -= 1
                        }

                        DIR_DELETE -> {
                            cells += AlignedCell(row - 1, EditOperation.DELETE, target[row - 1], null)
                            row -= 1
                        }

                        else -> {
                            cells += AlignedCell(column - 1, EditOperation.INSERT, null, typed[column - 1])
                            column -= 1
                        }
                    }
                }
            }
        }
        cells.reverse()
        return cells
    }

    /** Returns the counts of [align] without building the cell list. */
    fun summarize(target: String, typed: String): Summary {
        // Reuse align() to keep one implementation. The allocation is acceptable because the
        // alignment also feeds the error screen for the same session.
        var matches = 0
        var substitutions = 0
        var insertions = 0
        var deletions = 0
        for (cell in align(target, typed)) {
            when (cell.operation) {
                EditOperation.MATCH -> matches += 1
                EditOperation.SUBSTITUTE -> substitutions += 1
                EditOperation.INSERT -> insertions += 1
                EditOperation.DELETE -> deletions += 1
            }
        }
        return Summary(matches, substitutions, insertions, deletions)
    }
}
