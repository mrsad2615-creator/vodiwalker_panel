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
    /**
     * The stop a tap tool can find: the name the tab announces.
     *
     * `tab-*` is a test tag, and a test tag is not part of the view hierarchy that
     * `uiautomator` prints. The screenshot harness taps by content description, so
     * without this it had to guess a coordinate, and it guessed one that only worked
     * while the bar was under the system navigation inset.
     */
    const val TAB_LABEL_PREFIX = "tab-label-"
    const val thumbPrefix = "thumb-"
    fun thumbnail(id: Long) = "$thumbPrefix$id"
    fun album(name: String) = "album-$name"
    const val VIEWER = "viewer"

    /** The launch cover. It must not exist once the sequence has finished. */
    const val IGNITION = "ignition"
    const val PHOTOS_GRID = "photos-grid"

    /** The large page title. Its bounds are asserted, so it needs a stable name. */
    const val SCREEN_TITLE = "screen-title"
    const val MORE_BUTTON = "toolbar-more"

    // The home overflow menu. Three rows, each with its own tag so a test can
    // select one without depending on text, which changes with the locale.
    /**
     * The overflow button in the Photos toolbar: the same node as [MORE_BUTTON].
     *
     * Two names for one button is what let nine tests ask for a tag nothing applied, find
     * nothing, and report "Failed to inject touch input" -- which reads like a gesture
     * problem. Defined as the other constant rather than as a second string so the two
     * cannot drift apart again; `TestTagReachability` checks that every constant below is
     * applied to a composable.
     */
    const val OVERFLOW_BUTTON = MORE_BUTTON
    const val MENU_SELECT_ALL = "menu-select-all"
    const val MENU_VIEW = "menu-view"
    const val MENU_SETTINGS = "menu-settings"

    // Selection, from reference R3.
    const val EXIT_SELECTION = "selection-exit"
    const val SELECTION_COUNT = "selection-count"
    const val SELECTION_SHARE = "selection-share"
    const val SELECTION_DELETE = "selection-delete"
    const val SELECTION_SELECT_ALL = "selection-select-all"
    const val SELECTION_BAR = "selection-bar"
    const val SELECTION_ADD_TO_ALBUM = "selection-add-to-album"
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
    const val VIDEO_MUTE = "video-mute"

    /** The repeat mode control in the player's top bar. Displays the mode, cycles it. */
    const val VIDEO_REPEAT = "video-repeat"

    // The transport controls that were missing. Each is a real affordance a user asked for
    // by name, and each is tagged so that a test can prove the button exists, is enabled
    // when there is somewhere to go, and disabled when there is not.
    const val VIDEO_NEXT = "video-next"
    const val VIDEO_PREVIOUS = "video-previous"
    const val VIDEO_REWIND = "video-rewind"
    const val VIDEO_FORWARD = "video-forward"

    /** The "+10 s" flash in the middle of the picture. */
    const val VIDEO_SKIP_HINT = "video-skip-hint"

    /** The rate badge shown while a long press is holding the picture fast. */
    const val VIDEO_HOLD_BADGE = "video-hold-badge"

    /** The one-tap filter row under the gallery title, and one chip inside it. */
    const val FILTER_CHIPS = "filter-chips"
    fun filterChip(kind: String) = "filter-chip-$kind"

    /** The page a clip occupies inside the viewer, and the target that opens it. */
    fun viewerVideoPage(id: Long) = "viewer-video-$id"
    fun viewerVideoPlay(id: Long) = "viewer-video-play-$id"

    // Search.
    const val SEARCH_FIELD = "search-field"
    const val SEARCH_RESULTS = "search-results"

    /** The details sheet in the viewer. */
    const val DETAILS_SHEET = "details-sheet"

    // Highlights and Discover.
    const val HIGHLIGHTS_LIST = "highlights-list"
    const val DISCOVER_LIST = "discover-list"
    const val DISCOVER_ON_THIS_DAY = "discover-on-this-day"
    const val DISCOVER_FAVOURITES = "discover-favourites"
    const val DISCOVER_LARGEST = "discover-largest"
    fun highlight(key: String) = "highlight-$key"
    fun discoverItem(id: Long) = "discover-item-$id"
    fun discoverYear(key: String) = "discover-$key"

    // Custom albums.
    const val ADD_ALBUM = "add-album"
    const val ALBUM_NAME_FIELD = "album-name-field"
    const val ALBUM_NAME_CONFIRM = "album-name-confirm"
    const val ALBUM_DELETE_CONFIRM = "album-delete-confirm"
    const val ALBUM_MENU_RENAME = "album-menu-rename"
    const val ALBUM_MENU_DELETE = "album-menu-delete"
    const val ALBUM_MENU_PRIVATE = "album-menu-private"
    const val ALBUM_MENU = "album-menu"

    /**
     * The back control on the album detail screen.
     *
     * The screen had no tag here, and its back control is an icon whose only label is a
     * `contentDescription`. `onNodeWithText("Back")` cannot match that -- it is not text in
     * the hierarchy -- so the test failed for a reason unrelated to the navigation it was
     * checking. A control that a person recognises by shape needs a tag, not a word.
     */
    const val ALBUM_BACK = "album-back"
    fun customAlbum(id: Long) = "custom-album-$id"
    fun addToAlbumRow(id: Long) = "add-to-album-$id"
    const val SELECTION_NEW_ALBUM = "selection-new-album"

    // The photo filmstrip in the viewer.
    const val PHOTO_FILMSTRIP = "photo-filmstrip"
    fun filmstripThumb(id: Long) = "filmstrip-thumb-$id"

    // The video filmstrip.
    const val FILMSTRIP = "video-filmstrip"
    const val FILMSTRIP_HANDLE = "video-filmstrip-handle"
    fun filmstripCell(id: Long) = "filmstrip-cell-$id"

    // Rotate.
    const val ROTATE_90 = "rotate-90"
    const val ROTATE_CANCEL = "rotate-cancel"

    // Trash.
    const val TRASH_LIST = "trash-list"
    const val TRASH_BACK = "trash-back"
    const val TRASH_EMPTY = "trash-empty"
    const val TRASH_EMPTY_CONFIRM = "trash-empty-confirm"
    fun trashRestore(id: Long) = "trash-restore-$id"
    fun trashDelete(id: Long) = "trash-delete-$id"

    // Settings.
    const val SETTINGS_LIST = "settings-list"
    const val SETTINGS_BACK = "settings-back"
    const val GRID_SLIDER = "settings-grid-slider"
    const val SETTINGS_TRASH = "settings-trash"
    const val FILMSTRIP_SWITCH = "settings-filmstrip"
    fun themeOption(mode: String) = "settings-theme-$mode"

    /** A repeat mode row in Settings. Separate tags so a test can pick a mode by name. */
    fun repeatOption(mode: String) = "settings-repeat-$mode"
}
