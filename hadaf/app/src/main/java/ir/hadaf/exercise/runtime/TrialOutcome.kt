package ir.hadaf.exercise.runtime

/**
 * The result category of one trial.
 *
 * The four signal-detection categories are kept separate from the plain correct/incorrect
 * categories because d-prime needs them. An exercise that has no noise condition uses
 * [CORRECT] and [INCORRECT] only.
 */
enum class TrialOutcome {
    HIT,
    MISS,
    FALSE_ALARM,
    CORRECT_REJECTION,
    CORRECT,
    INCORRECT,

    /** The user did not respond within the deadline. Counted as a miss, never as a correct rejection. */
    NO_RESPONSE,
    ;

    val isCorrect: Boolean
        get() = this == HIT || this == CORRECT_REJECTION || this == CORRECT

    /** True when the trial can enter an accuracy or d-prime calculation. */
    val isScored: Boolean
        get() = this != NO_RESPONSE
}

/** Why a recorded trial was excluded from scoring. The reason is stored, never discarded. */
enum class ExclusionReason {
    /** The application lost the foreground during the trial. */
    APP_BACKGROUNDED,

    /** No response arrived before the response deadline. */
    RESPONSE_DEADLINE,

    /** The response arrived before the stimulus was drawn. Impossible; treated as a defect. */
    RESPONSE_BEFORE_STIMULUS,

    /** The measured latency was not positive, which means the clock was misused. */
    NEGATIVE_LATENCY,

    /** The latency was below the physical floor of the device. */
    BELOW_PHYSICAL_FLOOR,

    /** The stimulus geometry changed during the trial, for example because of a rotation. */
    GEOMETRY_CHANGED,

    /** The trial was repeated after an interruption and the original record stayed. */
    DUPLICATE_SUPERSEDED,
    ;

    val isUserFault: Boolean
        get() = this == RESPONSE_DEADLINE
}

/**
 * The physical floor of a response latency on an Android device with a 60 Hz display.
 *
 * One frame at 60 Hz is 16.7 ms, and a touch event must traverse the input pipeline. A
 * response faster than 100 ms cannot be a decision about the stimulus; it is a pre-planned or
 * accidental touch. HADAF excludes such trials instead of scoring them, and reports the count.
 * See docs/SCIENTIFIC_LIMITATIONS.md, section "Timing floors".
 */
const val PHYSICAL_FLOOR_MICROS: Long = 100_000L
