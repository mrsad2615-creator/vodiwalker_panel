package dev.hgallery.app.ui.components

/**
 * Stable selectors for instrumented tests.
 *
 * Kept in the main source set on purpose: a test tag that only exists in the
 * test source cannot be applied to the composable it is meant to select, and
 * `contentDescription` is user-facing text that is expected to change with the
 * locale.
 */
object HgTestTags {
    fun tab(name: String) = "tab-$name"
    const val thumbPrefix = "thumb-"
    fun thumbnail(id: Long) = "$thumbPrefix$id"
    fun album(name: String) = "album-$name"
    const val VIEWER = "viewer"
    fun viewerImage(id: Long) = "viewer-image-$id"
    const val VIEWER_PREVIOUS = "viewer-previous"
    const val VIEWER_NEXT = "viewer-next"
    const val PHOTOS_GRID = "photos-grid"
    const val VIEW_SWITCH = "photos-view-switch"

    // Selection, from reference R3.
    const val EXIT_SELECTION = "selection-exit"
    const val SELECTION_COUNT = "selection-count"
    const val SELECTION_SHARE = "selection-share"
    const val SELECTION_DELETE = "selection-delete"
    const val SELECTION_SELECT_ALL = "selection-select-all"
    const val SELECTION_BAR = "selection-bar"
    const val SELECT_BUTTON = "photos-select-button"
    fun tick(id: Long) = "tick-$id"

    // Video player.
    const val VIDEO_PLAYER = "video-player"
    const val VIDEO_PLAY_PAUSE = "video-play-pause"
    const val VIDEO_CENTRE_BUTTON = "video-centre-button"
    const val VIDEO_PROGRESS = "video-progress"
    const val VIDEO_TIMECODE = "video-timecode"
    const val VIDEO_SPEED = "video-speed"
    const val VIDEO_SPEED_MENU = "video-speed-menu"
    const val VIDEO_FILL = "video-fill"
    const val VIDEO_ASPECT_RATIO = "video-aspect-ratio"
    const val VIDEO_ASPECT_MENU = "video-aspect-menu"
    const val VIDEO_REPEAT = "video-repeat"
    const val VIDEO_REPEAT_MENU = "video-repeat-menu"
    const val VIDEO_GESTURE_LOCK = "video-gesture-lock"
    const val VIDEO_OVERFLOW = "video-overflow"
    const val VIDEO_OVERFLOW_MENU = "video-overflow-menu"
    const val VIDEO_AB_REPEAT = "video-ab-repeat"
    const val VIDEO_SLEEP_TIMER = "video-sleep-timer"
    const val VIDEO_SLEEP_TIMER_MENU = "video-sleep-timer-menu"

    // Search.
    const val SEARCH_FIELD = "search-field"
    const val SEARCH_RESULTS = "search-results"
}
