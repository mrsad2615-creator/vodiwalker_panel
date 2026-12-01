package ir.hadaf.ui.nav

/**
 * The navigation graph.
 *
 * Routes are string constants instead of a serialized object graph because the whole graph fits in
 * one file and every route needs a readable string for the back-stack test. A route that takes an
 * argument appends it after a slash.
 */
object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val TRAINING = "training"
    const val ANALYTICS = "analytics"
    const val LIBRARY = "library"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val BACKUP = "settings/backup"

    const val LAB = "lab/{labId}"
    const val EXERCISE_INTRO = "exercise/{exerciseId}"
    const val VISION_RUN = "vision/run/{exerciseId}"
    const val BRAIN_RUN = "brain/run/{exerciseId}"
    const val TYPE_RUN = "type/run/{exerciseId}"
    const val READ_RUN = "read/run/{contentId}"
    const val RESULTS = "results/{sessionUid}"
    const val SCIENCE_DETAIL = "library/exercise/{exerciseId}"

    fun lab(labId: String) = "lab/$labId"

    fun exerciseIntro(exerciseId: String) = "exercise/$exerciseId"

    fun visionRun(exerciseId: String) = "vision/run/$exerciseId"

    fun brainRun(exerciseId: String) = "brain/run/$exerciseId"

    fun typeRun(exerciseId: String) = "type/run/$exerciseId"

    fun readRun(contentId: String) = "read/run/$contentId"

    fun results(sessionUid: String) = "results/$sessionUid"

    fun scienceDetail(exerciseId: String) = "library/exercise/$exerciseId"

    /** The four tabs of the bottom bar, in order. */
    val tabs: List<String> = listOf(HOME, TRAINING, ANALYTICS, LIBRARY)
}
