package dev.hgallery.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The paging arithmetic, at the boundaries.
 *
 * The important case is the library whose size is an exact multiple of the page size: the
 * last full page is followed by an empty one, and a loop that advances by the requested
 * limit rather than the rows read, or that stops only on a short page it never sees, either
 * loops or loses rows. Both happened in similar code elsewhere; neither is visible in a
 * screenshot of a small library.
 */
class PageCursorTest {

    @Test
    fun aShortPageEndsTheRead() {
        assertTrue(PageCursor.isDone(rowsRead = 0, pageSize = 500))
        assertTrue(PageCursor.isDone(rowsRead = 499, pageSize = 500))
        assertFalse(PageCursor.isDone(rowsRead = 500, pageSize = 500))
    }

    @Test
    fun anExactlyFullLibraryEndsOnTheEmptyPage() {
        // 1000 rows, 500 per page: full, full, empty. The third request is what proves the
        // loop terminates, and it is why an empty page has to count as done.
        var offset = 0
        val pages = mutableListOf<Int>()
        val remaining = 1000
        while (true) {
            val rows = (remaining - offset).coerceAtMost(500).coerceAtLeast(0)
            pages += rows
            if (PageCursor.isDone(rows, 500)) break
            offset = PageCursor.advance(offset, rows)
            if (pages.size > 10) break // guard: a regression would loop forever
        }
        assertEquals(listOf(500, 500, 0), pages)
    }

    @Test
    fun everyRowIsReadExactlyOnce() {
        // The property that matters: the pages partition the library. Summing them must
        // equal the size, with no row read twice and none skipped.
        val total = 7_321
        var offset = 0
        var seen = 0
        var pages = 0
        while (true) {
            val rows = (total - offset).coerceAtMost(500).coerceAtLeast(0)
            seen += rows
            pages++
            if (PageCursor.isDone(rows, 500)) break
            offset = PageCursor.advance(offset, rows)
            if (pages > 100) break
        }
        assertEquals(total, seen)
        // 14 full pages of 500 (7000), one page of 321, and that page is short so the
        // loop stops without asking for a fifteenth time. No empty page is requested
        // when the library size is not an exact multiple, which is the cost the exact
        // multiple case pays and this one does not.
        assertEquals(15, pages)
    }

    @Test
    fun theOffsetAdvancesByRowsReadNotByTheLimit() {
        // A short page in the middle is the case `nextOffset` would get wrong. A page that
        // returns 120 rows when 500 were asked for has moved by 120.
        assertEquals(120, PageCursor.advance(offset = 0, rowsRead = 120))
        assertEquals(620, PageCursor.advance(offset = 500, rowsRead = 120))
    }

    @Test
    fun anEmptyFirstPageIsDone() {
        // No media permission, or an empty library. Neither is an error and neither should
        // ask again.
        assertTrue(PageCursor.isDone(rowsRead = 0, pageSize = 500))
    }

    @Test
    fun aPageSizeOfZeroIsRefusedRatherThanLooping() {
        // `isDone(0, 0)` would be false and the caller would ask forever. Failing loudly at
        // the call is better than a hang inside a query loop.
        val failures = listOf(
            runCatching { PageCursor.isDone(rowsRead = 0, pageSize = 0) }.isFailure,
            runCatching { PageCursor.nextOffset(offset = 0, pageSize = 0) }.isFailure,
            runCatching { PageCursor.advance(offset = -1, rowsRead = 0) }.isFailure,
        )
        assertTrue(failures.all { it }, "a non-positive page size or a negative offset must throw")
    }
}
