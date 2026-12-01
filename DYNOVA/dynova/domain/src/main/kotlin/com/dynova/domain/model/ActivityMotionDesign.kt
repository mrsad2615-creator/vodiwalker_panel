package com.dynova.domain.model

/** DYNOVA's own activity motion designs, inspired by platform guidance, not Material tokens. */
data class ActivityMotionDesign(
    val openingStiffness: Float,
    val openingDamping: Float,
    val closingStiffness: Float,
    val fadeStart: Float,
    val fadeEnd: Float,
    val contentInitialScale: Float
)

/** Urgent events resolve fast and without bounce; ambient events may feel slightly more fluid. */
fun activityMotionDesign(category: ActivityVisualCategory?): ActivityMotionDesign = when (category) {
    ActivityVisualCategory.MUSIC        -> ActivityMotionDesign(500f, .92f, 700f, .16f, .73f, .975f)
    ActivityVisualCategory.CALL         -> ActivityMotionDesign(840f, 1f, 800f, .10f, .64f, 1f)
    ActivityVisualCategory.NOTIFICATION -> ActivityMotionDesign(650f, 1f, 760f, .12f, .70f, .99f)
    ActivityVisualCategory.BATTERY      -> ActivityMotionDesign(560f, .90f, 680f, .18f, .74f, .975f)
    ActivityVisualCategory.TIMER        -> ActivityMotionDesign(580f, 1f, 740f, .16f, .70f, .99f)
    ActivityVisualCategory.CONNECTIVITY -> ActivityMotionDesign(620f, .94f, 710f, .15f, .72f, .98f)
    ActivityVisualCategory.VOLUME       -> ActivityMotionDesign(900f, 1f, 850f, .10f, .66f, 1f)
    ActivityVisualCategory.DND          -> ActivityMotionDesign(470f, 1f, 680f, .22f, .76f, .995f)
    ActivityVisualCategory.RINGER       -> ActivityMotionDesign(720f, .96f, 780f, .13f, .69f, .985f)
    ActivityVisualCategory.FLASHLIGHT   -> ActivityMotionDesign(760f, .92f, 800f, .12f, .68f, .98f)
    null -> ActivityMotionDesign(620f, 1f, 760f, .15f, .72f, .99f)
}

data class ActivitySpring(val dampingRatio: Float, val stiffness: Float)

/** User styles modulate the design without discarding its per-activity character. */
fun activitySpring(design: ActivityMotionDesign, style: IslandMotionStyle?, opening: Boolean): ActivitySpring {
    val baseDamping = if (opening) design.openingDamping else 1f
    val dampingDelta = when (style) {
        IslandMotionStyle.EXPRESSIVE -> -.08f
        IslandMotionStyle.SOFT -> .04f
        else -> 0f
    }
    val speed = when (style) {
        IslandMotionStyle.EXPRESSIVE -> 1.08f
        IslandMotionStyle.SOFT -> .95f
        else -> 1f
    }
    return ActivitySpring((baseDamping + dampingDelta).coerceIn(.82f, 1.08f),
        (if (opening) design.openingStiffness else design.closingStiffness) * speed)
}

/** Bounded, complementary crossfade; no overshoot or negative alpha. */
fun activityPanelAlpha(design: ActivityMotionDesign, progress: Float): Float =
    ((progress.coerceIn(0f, 1f) - design.fadeStart) / (design.fadeEnd - design.fadeStart)).coerceIn(0f, 1f)
