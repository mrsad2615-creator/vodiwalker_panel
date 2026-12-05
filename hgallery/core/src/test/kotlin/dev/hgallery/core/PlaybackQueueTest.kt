package dev.hgallery.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The queue's identity rule, and the navigation the player's buttons read.
 *
 * The identity rule is the one that fixes a real intermittent bug, so it is the one worth
 * the most tests: a refreshed queue that describes the same clips must return the same
 * instance, and a queue that gained or lost a clip must not.
 */
class PlaybackQueueTest {

    private fun item(id: Long, durationMs: Long = 1_000L, dateMs: Long = id * 1_000L) = MediaItem(
        id = id,
        uri = "content://media/video/$id",
        displayName = "clip-$id.mp4",
        mimeType = "video/mp4",
        sizeBytes = 1_000L,
        dateTakenMs = dateMs,
        width = 1920,
        height = 1080,
        durationMs = durationMs,
    )

    private fun photo(id: Long, dateMs: Long = id * 1_000L) = MediaItem(
        id = id,
        uri = "content://media/image/$id",
        displayName = "photo-$id.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 1_000L,
        dateTakenMs = dateMs,
        width = 1920,
        height = 1080,
    )

    // ------------------------------------------------------------ ordering

    @Test
    fun onlyVideosAreQueued() {
        // Dates given explicitly: the helper's default (`id * 1000`) makes a larger id an
        // *older* clip, and the queue is newest first, so relying on it here would have
        // asserted the ordering rule by accident and hidden which rule failed.
        val queue = PlaybackQueue.from(
            listOf(item(1, dateMs = 3_000), photo(2), item(3, dateMs = 1_000)),
        )
        assertEquals(listOf(1L, 3L), queue.ids)
    }

    @Test
    fun theQueueIsNewestFirst() {
        val queue = PlaybackQueue.from(
            listOf(item(1, dateMs = 1_000), item(2, dateMs = 3_000), item(3, dateMs = 2_000)),
        )
        assertEquals(listOf(2L, 3L, 1L), queue.ids)
    }

    @Test
    fun clipsWithTheSameTimestampKeepADeterministicOrder() {
        // Two clips exported in the same second must not swap places between reloads, or
        // "next" means something different each time the library is re-read.
        val a = PlaybackQueue.from(listOf(item(5, dateMs = 7_000), item(9, dateMs = 7_000)))
        val b = PlaybackQueue.from(listOf(item(9, dateMs = 7_000), item(5, dateMs = 7_000)))
        assertEquals(a.ids, b.ids)
        assertEquals(listOf(9L, 5L), a.ids)
    }

    // ------------------------------------------------------------ the identity rule

    @Test
    fun aRefreshThatChangesNoClipKeepsTheSameInstance() {
        // This is the fix. `MediaStore` re-reads every row after any change anywhere in the
        // library; the player must not treat that as a new queue.
        val first = PlaybackQueue.from(listOf(item(1), item(2)))
        val refreshed = listOf(item(1), item(2))
        assertSame(first, PlaybackQueue.stable(first, refreshed))
    }

    @Test
    fun metadataChangesAloneDoNotMakeANewQueue() {
        // A thumbnail generated, a duration re-read, a favourite written: all of these
        // change the item and none of them change what plays next.
        val first = PlaybackQueue.from(
            listOf(
                item(1, durationMs = 1_000, dateMs = 2_000),
                item(2, durationMs = 2_000, dateMs = 1_000),
            ),
        )
        val refreshed = listOf(
            item(1, durationMs = 9_999, dateMs = 2_000),
            item(2, durationMs = 8_888, dateMs = 1_000),
        )
        val stable = PlaybackQueue.stable(first, refreshed)
        assertSame(first, stable)
        // The queue kept is the first one, durations included: a caller that needed the
        // refreshed metadata would be asking `stable` the wrong question.
        assertEquals(1_000L, stable.items[0].durationMs)
    }

    @Test
    fun aClipAddedMakesANewQueue() {
        val first = PlaybackQueue.from(listOf(item(1, dateMs = 2_000)))
        val grown = PlaybackQueue.stable(
            first,
            listOf(item(1, dateMs = 2_000), item(2, dateMs = 1_000)),
        )
        assertEquals(listOf(1L, 2L), grown.ids)
    }

    @Test
    fun aClipRemovedMakesANewQueue() {
        val first = PlaybackQueue.from(listOf(item(1), item(2)))
        val shrunk = PlaybackQueue.stable(first, listOf(item(1)))
        assertEquals(listOf(1L), shrunk.ids)
    }

    @Test
    fun reorderingMakesANewQueue() {
        // Same members, different sequence: "next" would be a different clip.
        val first = PlaybackQueue.from(listOf(item(1, dateMs = 2_000), item(2, dateMs = 1_000)))
        val reordered = PlaybackQueue.stable(
            first,
            listOf(item(1, dateMs = 1_000), item(2, dateMs = 2_000)),
        )
        assertEquals(listOf(2L, 1L), reordered.ids)
    }

    @Test
    fun theFirstQueueIsBuiltRatherThanReturningNull() {
        assertFalse(PlaybackQueue.stable(null, emptyList()).unchangedFrom(null))
        assertEquals(0, PlaybackQueue.stable(null, emptyList()).size)
    }

    @Test
    fun anEmptyRefreshOfAnEmptyLibraryIsStable() {
        val first = PlaybackQueue.from(emptyList())
        assertSame(first, PlaybackQueue.stable(first, emptyList()))
    }

    // ------------------------------------------------------------ navigation

    @Test
    fun nextAndPreviousDoNotWrap() {
        // Wrapping is the repeat mode's decision, not the queue's: a "next" button that
        // silently returns to the first clip hides the fact that the queue ended.
        val queue = PlaybackQueue.from(listOf(item(2), item(1), item(0)))
        assertEquals(2L, queue.ids.first())
        assertEquals(1L, queue.next(2)?.id)
        assertEquals(0L, queue.next(1)?.id)
        assertEquals(null, queue.next(0))
        assertEquals(null, queue.previous(2))
        assertEquals(2L, queue.previous(1)?.id)
    }

    @Test
    fun theButtonsAreDisabledAtTheEndsRatherThanDoingNothing() {
        val queue = PlaybackQueue.from(listOf(item(2), item(1)))
        assertFalse(queue.canGoNext(1))
        assertTrue(queue.canGoNext(2))
        assertFalse(queue.canGoPrevious(2))
        assertTrue(queue.canGoPrevious(1))
    }

    @Test
    fun aClipThatIsNoLongerInTheQueueHasNoNeighbours() {
        // The file was deleted while it played. Both directions are disabled rather than
        // jumping to an arbitrary end of the queue.
        val queue = PlaybackQueue.from(listOf(item(1), item(2)))
        assertEquals(null, queue.next(99))
        assertEquals(null, queue.previous(99))
        assertFalse(queue.canGoNext(99))
        assertFalse(queue.canGoPrevious(99))
    }

    @Test
    fun aSingleClipHasNoNeighbours() {
        val queue = PlaybackQueue.from(listOf(item(1)))
        assertFalse(queue.canGoNext(1))
        assertFalse(queue.canGoPrevious(1))
    }
}
