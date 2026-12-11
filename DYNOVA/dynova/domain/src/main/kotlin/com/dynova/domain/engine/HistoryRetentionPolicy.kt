package com.dynova.domain.engine

import com.dynova.domain.model.NotificationHistoryItem

/**
 * The rules that decide what survives in the notification history.
 *
 * `NotificationHistoryStore` enforces all of this inline, between a mutex, a disk file and
 * an `AtomicFile` handle, so none of it could be exercised without an Android runtime. The
 * rules themselves have nothing to do with storage — they are three pure decisions:
 *
 *  * is this the same notification arriving twice?
 *  * what happens when the list is full?
 *  * what do we keep after a given amount of time?
 *
 * Each of those has a wrong answer that the user notices. Deduplicate too eagerly and two
 * genuinely separate messages collapse into one. Deduplicate too little and a chatty group
 * chat fills the whole screen with the same message. Cap in the wrong place and the newest
 * notification is the one that gets dropped. And a retention window that is off by its
 * boundary hides the one thing the user opened the history to find.
 */
object HistoryRetentionPolicy {

    /** How many entries the store holds by default. */
    const val DEFAULT_CAPACITY = 80

    /**
     * Two notifications closer together than this are treated as the same event.
     *
     * Android reposts an ongoing notification whenever its content changes, and a
     * `setOnlyAlertOnce` notification can be posted several times for one thing happening.
     * Two seconds is long enough to cover a repost and short enough that a person typing
     * two short messages does not lose the second.
     */
    const val DUPLICATE_WINDOW_MS = 2_000L

    /**
     * Whether [candidate] is the same event as one already in [existing].
     *
     * "The same" means: the same app, the same title, the same body, and within
     * [DUPLICATE_WINDOW_MS]. All four matter. Matching on the key alone would collapse two
     * conversations in one app; matching on text alone would collapse the same message
     * from two different apps, which is exactly what happens when a notification is
     * mirrored.
     */
    fun isDuplicate(existing: List<NotificationHistoryItem>, candidate: NotificationHistoryItem): Boolean =
        existing.any { it.isSameEventAs(candidate) }

    private fun NotificationHistoryItem.isSameEventAs(other: NotificationHistoryItem): Boolean =
        packageName == other.packageName &&
            title == other.title &&
            body == other.body &&
            kotlin.math.abs(timestampMs - other.timestampMs) < DUPLICATE_WINDOW_MS

    /**
     * The list after recording [item].
     *
     * Two things happen, in this order, and the order matters. The duplicate is removed
     * first, so a repost of an older item moves it to the top rather than leaving a stale
     * copy below — otherwise a long-running timer or a music player stays pinned at the
     * bottom of the history forever while its copies cycle through above. Then the new item
     * goes on the front and the list is truncated, so the cap always drops the *oldest*
     * entry.
     */
    fun record(
        existing: List<NotificationHistoryItem>,
        item: NotificationHistoryItem,
        capacity: Int = DEFAULT_CAPACITY
    ): List<NotificationHistoryItem> {
        if (capacity <= 0) return emptyList()
        val deduplicated = existing.filterNot { it.isSameEventAs(item) }
        return (listOf(item) + deduplicated).take(capacity)
    }

    /**
     * The list truncated to [capacity], keeping the front.
     *
     * Used on load. A file written by an older build with a larger cap — or hand-edited —
     * must not leave the store holding more than it says it holds.
     */
    fun enforceCapacity(
        existing: List<NotificationHistoryItem>,
        capacity: Int = DEFAULT_CAPACITY
    ): List<NotificationHistoryItem> {
        if (capacity <= 0) return emptyList()
        return existing.take(capacity)
    }

    /**
     * The list after deleting [id]. An unknown id is not an error — the entry may already
     * have been evicted by the cap, and a delete that throws in that case makes the trash
     * button unreliable exactly when the list is busiest.
     */
    fun delete(existing: List<NotificationHistoryItem>, id: String): List<NotificationHistoryItem> =
        existing.filterNot { it.id == id }

    /**
     * The list with every entry older than [retentionMs] removed, keeping order.
     *
     * The boundary is inclusive of the window: an entry exactly `retentionMs` old is kept,
     * because "the last hour" should include the thing that happened an hour ago to the
     * millisecond. A zero or negative retention means "keep nothing older than now", which
     * is a legitimate way to clear the list without touching disk.
     */
    fun prune(
        existing: List<NotificationHistoryItem>,
        nowMs: Long,
        retentionMs: Long
    ): List<NotificationHistoryItem> {
        if (retentionMs <= 0L) return emptyList()
        val cutoff = nowMs - retentionMs
        return existing.filter { it.timestampMs >= cutoff }
    }

    /**
     * The list after an app's history is cleared.
     *
     * Used by the per-app control panel: "forget everything from Telegram" must not also
     * forget the bank's transfer confirmation.
     */
    fun removePackage(existing: List<NotificationHistoryItem>, packageName: String): List<NotificationHistoryItem> =
        existing.filterNot { it.packageName == packageName }

    /**
     * The list after re-evaluating which entries can still be opened.
     *
     * `canOpen` is not a property of the stored message — it says whether that
     * notification is still live in the shade right now. Everything restored from disk
     * starts closed, and this is what re-opens the ones that are still there.
     */
    fun updateOpenability(
        existing: List<NotificationHistoryItem>,
        activeKeys: Set<String>
    ): List<NotificationHistoryItem> =
        existing.map { it.copy(canOpen = it.notificationKey in activeKeys) }

    /**
     * The entries that are safe to keep when the user has switched privacy on.
     *
     * The store writes whatever it is given. If a user turns on "hide content" after a few
     * weeks of history, everything already on disk is still there in plain text —
     * including OTPs. This is the rewrite: it keeps each entry's identity, app, and time,
     * and drops the text, which is what the user believes they asked for.
     *
     * Entries already flagged redacted are left untouched so the operation is idempotent.
     */
    fun redactAll(existing: List<NotificationHistoryItem>): List<NotificationHistoryItem> =
        existing.map { item ->
            if (item.wasRedacted) item
            else item.copy(
                title = null,
                body = null,
                otpCode = null,
                wasRedacted = true
            )
        }

    /** How many entries from one app there are, used by the per-app control screen. */
    fun countForPackage(existing: List<NotificationHistoryItem>, packageName: String): Int =
        existing.count { it.packageName == packageName }

    /**
     * The distinct apps present in the history, in the order they last appeared.
     *
     * This is how the history screen builds its filter row without a second query: the
     * first time an app appears in the list is its most recent notification.
     */
    fun distinctPackages(existing: List<NotificationHistoryItem>): List<String> =
        existing.map { it.packageName }.distinct()

    /**
     * Splits the history at a point in time, for the "Today" and "Earlier" sections.
     *
     * Returns today's entries first, newest first, then everything older. The split is by
     * epoch day so a notification at 23:59 and one at 00:01 fall on either side, which is
     * what a user means by "today".
     */
    fun splitByDay(
        existing: List<NotificationHistoryItem>,
        nowMs: Long,
        dayLengthMs: Long = 86_400_000L
    ): Pair<List<NotificationHistoryItem>, List<NotificationHistoryItem>> {
        if (dayLengthMs <= 0L) return existing to emptyList()
        val startOfToday = nowMs - (nowMs % dayLengthMs)
        val (today, earlier) = existing.partition { it.timestampMs >= startOfToday }
        return today to earlier
    }
}
