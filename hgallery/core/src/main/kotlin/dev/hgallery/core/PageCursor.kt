package dev.hgallery.core

/**
 * The offset arithmetic for paging through a `ContentResolver` query.
 *
 * ## Why this is a separate object
 *
 * Reading a library in pages has one job that is easy to get wrong and hard to see when it
 * is wrong: deciding when to stop. The loop is "request a page, append it, advance, repeat
 * until a short page arrives". Three bugs live in that sentence:
 *
 *  - stopping on `size == PAGE_SIZE` instead of `size < PAGE_SIZE` loses nothing but adds
 *    one empty query at the end;
 *  - stopping on `size < PAGE_SIZE` with a library whose size is an exact multiple of the
 *    page size does one extra query, which is correct but costs a round trip;
 *  - advancing the offset by anything other than the number of rows actually read skips
 *    rows or repeats them.
 *
 * The version that was in `MediaRepository` did none of this at all, because it issued one
 * unbounded query. That query is silently truncated by the `CursorWindow` past roughly two
 * megabytes, so the failure was not "slightly wrong" but "the oldest half of the library is
 * missing and nothing says so".
 *
 * Keeping the arithmetic here means a unit test can pin it without a device or a
 * MediaStore, which is the only way this will stay right through later edits.
 *
 * ## The contract
 *
 * A pager asks [nextOffset] what to request, reads rows, and reports how many it got with
 * [afterPage]. [isDone] says when to stop. All three are pure.
 */
object PageCursor {

    /**
     * @param offset rows already read.
     * @param pageSize rows requested per query. Must be positive.
     * @return the offset to request next.
     */
    fun nextOffset(offset: Int, pageSize: Int): Int {
        require(pageSize > 0) { "page size must be positive, was $pageSize" }
        require(offset >= 0) { "offset must not be negative, was $offset" }
        return offset + pageSize
    }

    /**
     * The offset to request, given how many rows the last page actually returned.
     *
     * This is the one that matters. `QUERY_ARG_OFFSET` is a row offset into the sorted
     * result, so the next request must start after the last row *read*, not after the last
     * row *requested*: a page that came back short has moved the cursor by fewer rows than
     * the limit asked for, and using the limit would skip the difference.
     *
     * @param offset the offset the last query used.
     * @param rowsRead how many rows that query returned.
     */
    fun advance(offset: Int, rowsRead: Int): Int {
        require(rowsRead >= 0) { "rows read must not be negative, was $rowsRead" }
        return offset + rowsRead
    }

    /**
     * Whether the pager should stop.
     *
     * A short page means the query had nothing beyond it, so it is the last one. A zero-row
     * page means the same thing and is the case that terminates a library whose size is an
     * exact multiple of [pageSize] -- without this, the loop would ask forever at an offset
     * past the end and get zero rows each time, which does not terminate in the version
     * that only checks `rowsRead < pageSize` on a page it never receives.
     *
     * An empty page is therefore both "not full" and "nothing there", and one check covers
     * both. It is written out because the two-readings-of-one-number is the reason this
     * function exists rather than an inline `<`.
     */
    fun isDone(rowsRead: Int, pageSize: Int): Boolean {
        require(pageSize > 0) { "page size must be positive, was $pageSize" }
        require(rowsRead >= 0) { "rows read must not be negative, was $rowsRead" }
        return rowsRead < pageSize
    }
}
