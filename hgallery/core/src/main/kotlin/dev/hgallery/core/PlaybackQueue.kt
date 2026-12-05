package dev.hgallery.core

/**
 * The playback queue, as a value that does not change identity for no reason.
 *
 * ## The defect this exists for
 *
 * The shell built the video queue like this:
 *
 * ```kotlin
 * val videoQueue = remember(items) { videoQueueOf(items) }
 * ```
 *
 * and passed it straight to the player, where an effect keyed on the queue decides what
 * happens at the end of a clip. `MediaStore` notifies once per changed row, and the
 * observer coalesces a burst into one reload -- but a reload produces a *new list
 * instance* whether or not anything in it changed, and `items` therefore has a new
 * identity after every notification.
 *
 * A new identity means a new `remember` key, a new queue, and the player's end-of-clip
 * effect re-runs. On a library with any file activity at all -- a download finishing, a
 * screenshot being written, a photo syncing from a computer -- that re-runs while a video
 * is playing. When it re-runs at the wrong moment, it acts on an end-of-clip decision
 * that belongs to the clip that has already finished.
 *
 * The visible result is a clip that jumps to another one, or to itself, without the user
 * asking. It is intermittent by nature, which is why it survived: a still library never
 * shows it.
 *
 * ## The rule
 *
 * What matters to the player is **the sequence of clip ids**, not the objects. A queue
 * whose ids are unchanged is the same queue even if the thumbnails, names, durations or
 * favourites of its members have since been refreshed -- and they change constantly,
 * because a thumbnail is generated lazily and a favourite is written by this app.
 *
 * So the identity is the ids. [ids] is the key, and [unchangedFrom] is the comparison a
 * screen can make to decide whether it is looking at a new queue or the same queue with
 * new contents.
 */
data class PlaybackQueue(
    /** Only videos, newest first. */
    val items: List<MediaItem>,
) {

    /** The values the player navigates by. */
    val ids: List<Long> = items.map { it.id }

    val size: Int get() = items.size

    /** The position of [id], or -1. */
    fun indexOf(id: Long): Int = items.indexOfFirst { it.id == id }

    /** The clip at [index], or null outside the range. */
    fun at(index: Int): MediaItem? = items.getOrNull(index)

    /** The clip after [id], or null at the end or when [id] is absent. */
    fun next(id: Long): MediaItem? = indexOf(id).takeIf { it >= 0 }?.let { at(it + 1) }

    /** The clip before [id], or null at the start or when [id] is absent. */
    fun previous(id: Long): MediaItem? = indexOf(id).takeIf { it > 0 }?.let { at(it - 1) }

    /**
     * The one-line caption for a strip cell: the length, and nothing else.
     *
     * A file name is not used because a strip cell is about 80 dp wide and a truncated name
     * reads as noise. The cell still gets a spoken label from the media, which the strip
     * supplies.
     */
    fun badgeOf(item: MediaItem): String = DurationFormatter.badge(item.durationMs)

    /** Whether a control that moves to another clip should be enabled. */
    fun canGoNext(id: Long): Boolean = next(id) != null

    fun canGoPrevious(id: Long): Boolean = previous(id) != null

    /**
     * True when [previous] describes the same clips in the same order.
     *
     * Deliberately not `items == other.items`: two lists of the same clips whose durations
     * were re-read are the same queue for the purpose of deciding what plays next, and
     * comparing the whole item would report them as different and reintroduce the churn.
     */
    fun unchangedFrom(previous: PlaybackQueue?): Boolean = previous != null && previous.ids == ids

    companion object {
        /**
         * Builds the queue from a media list.
         *
         * Kept here rather than in the screen so that the ordering lives in one place and
         * the screen cannot quietly hold a differently-ordered list.
         */
        fun from(items: List<MediaItem>): PlaybackQueue =
            PlaybackQueue(items.filter { it.isVideo }
                .sortedWith(compareByDescending<MediaItem> { it.dateTakenMs }.thenByDescending { it.id }))

        /**
         * Returns [previous] when its clips are unchanged, so a caller can keep a stable
         * reference across an unrelated refresh.
         *
         * This is the function the shell uses. Returning the previous instance is the
         * point: a `remember` keyed on the result then does not invalidate.
         */
        fun stable(previous: PlaybackQueue?, items: List<MediaItem>): PlaybackQueue {
            val rebuilt = from(items)
            return if (rebuilt.unchangedFrom(previous)) previous ?: rebuilt else rebuilt
        }

        /**
         * The videos that follow [id] in the **full timeline**, videos only, starting with
         * the next one.
         *
         * This is not the same question as [next]. The viewer pages through every item, photo
         * or video, so "the clip after this one" is the next video the user would reach by
         * swiping -- and a photograph in between must not change it. The grid's player uses
         * [next] because it plays the video queue; the viewer's hand-over uses this.
         *
         * Kept on the queue so that every ordering rule about video lives in one file. The
         * current clip is not included: a player is given the item to play, not the list up
         * to it.
         */
        fun videosAfter(timeline: List<MediaItem>, id: Long): List<MediaItem> {
            val index = timeline.indexOfFirst { it.id == id }
            if (index < 0) return emptyList()
            return timeline.drop(index + 1).filter { it.isVideo }
        }
    }
}
