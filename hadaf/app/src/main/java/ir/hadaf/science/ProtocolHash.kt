package ir.hadaf.science

/**
 * A stable fingerprint of the exercise protocol.
 *
 * Every saved session stores the hash of the protocol that produced it. When an exercise changes in
 * a way that makes old and new results incomparable, the hash changes, and the analytics screen can
 * then refuse to join the two series into one line.
 *
 * The value is a short digest of the exercise id and the current protocol revision. It is not a
 * security control; it is a data-integrity control.
 */
fun protocolHash(exerciseId: String): String {
    val revision = PROTOCOL_REVISIONS[exerciseId] ?: 1
    var hash = 1125899906842597L
    for (char in exerciseId) {
        hash = 31 * hash + char.code
    }
    hash = 31 * hash + revision
    return "v${revision}-${(hash and 0xFFFFFFFFL).toString(16)}"
}

/**
 * The protocol revision of each exercise.
 *
 * Raise a revision only when a change makes results across the change incomparable: a different
 * trial count, a different response deadline, a different difficulty ladder. A cosmetic change does
 * not raise a revision.
 */
private val PROTOCOL_REVISIONS: Map<String, Int> = mapOf(
    ExerciseCatalog.VISION_SEARCH to 1,
    ExerciseCatalog.VISION_DISCRIMINATION to 1,
    ExerciseCatalog.VISION_TRACKING to 1,
    ExerciseCatalog.VISION_PERIPHERAL to 1,
    ExerciseCatalog.VISION_SEQUENCE to 1,
    ExerciseCatalog.TYPE_TIMED to 1,
    ExerciseCatalog.TYPE_ACCURACY to 1,
    ExerciseCatalog.TYPE_RHYTHM to 1,
    ExerciseCatalog.READ_CONTROLLED to 1,
    ExerciseCatalog.READ_RSVP to 1,
    ExerciseCatalog.BRAIN_NBACK to 1,
    ExerciseCatalog.BRAIN_FLANKER to 1,
    ExerciseCatalog.BRAIN_SWITCH to 1,
    ExerciseCatalog.BRAIN_SEQUENCE to 1,
    ExerciseCatalog.BRAIN_ARITHMETIC to 1,
)
