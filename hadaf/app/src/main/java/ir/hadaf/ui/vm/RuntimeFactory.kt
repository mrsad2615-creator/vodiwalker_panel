package ir.hadaf.ui.vm

import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.labs.brain.ArithmeticRuntime
import ir.hadaf.labs.brain.FlankerRuntime
import ir.hadaf.labs.brain.NBackRuntime
import ir.hadaf.labs.brain.SequenceSpanRuntime
import ir.hadaf.labs.brain.TaskSwitchRuntime
import ir.hadaf.labs.vision.DiscriminationRuntime
import ir.hadaf.labs.vision.PeripheralRuntime
import ir.hadaf.labs.vision.TrackingRuntime
import ir.hadaf.labs.vision.VisualSearchRuntime
import ir.hadaf.labs.vision.VisualSequenceRuntime
import ir.hadaf.science.ExerciseCatalog

/**
 * Builds the runtime for an exercise identifier.
 *
 * The unsafe cast is the one place in the application where a generic type is erased. It is safe for
 * a structural reason: each exercise identifier maps to exactly one runtime class, and each runtime
 * class has exactly one stimulus type and one response type. The screen that renders a search
 * display is also the screen that submits a [ir.hadaf.labs.vision.SearchResponse], and the `when`
 * in this file is the only way an identifier becomes a runtime.
 *
 * A wrong pairing therefore requires editing this file, which is reviewed.
 */
object RuntimeFactory {

    @Suppress("UNCHECKED_CAST")
    fun forExercise(exerciseId: String): ExerciseRuntime<Any, Any>? = when (exerciseId) {
        ExerciseCatalog.VISION_SEARCH -> VisualSearchRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.VISION_DISCRIMINATION -> DiscriminationRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.VISION_TRACKING -> TrackingRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.VISION_PERIPHERAL -> PeripheralRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.VISION_SEQUENCE -> VisualSequenceRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.BRAIN_NBACK -> NBackRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.BRAIN_FLANKER -> FlankerRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.BRAIN_SWITCH -> TaskSwitchRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.BRAIN_SEQUENCE -> SequenceSpanRuntime() as ExerciseRuntime<Any, Any>
        ExerciseCatalog.BRAIN_ARITHMETIC -> ArithmeticRuntime() as ExerciseRuntime<Any, Any>
        else -> null
    }

    /** True when the exercise is driven by a [TrialRunner] instead of a text engine. */
    fun isTrialBased(exerciseId: String): Boolean = forExercise(exerciseId) != null
}
