package com.dynova.testing

import com.dynova.domain.engine.HistoryRetentionPolicy as P
import com.dynova.domain.model.NotificationHistoryItem
import org.junit.Assert.*
import org.junit.Test

/**
 * Notification history retention.
 *
 * The store is 160 lines wrapped around a mutex, an AtomicFile and WorkManager-free disk
 * I/O, so none of its rules were reachable in a test. The rules are the interesting part
 * and they are now pure.
 *
 * Each rule has a wrong answer a user would notice within a week:
 *
 *  * dedupe too eagerly and two real messages become one
 *  * dedupe too little and a group chat fills the whole history with one line
 *  * cap the wrong end and the newest notification is the one that disappears
 *  * get the retention boundary wrong and the thing you opened history to find is gone
 */
class NotificationHistoryTests {

    private var seq = 0

    private fun item(
        pkg: String = "com.telegram",
        title: String? = "Sara",
        body: String? = "hello",
        ts: Long = 1_000L,
        otp: String? = null,
        redacted: Boolean = false,
        key: String = "k${seq}_${ts}"
    ) = NotificationHistoryItem(
        id = "id${seq++}",
        notificationKey = key,
        packageName = pkg,
        appName = pkg.substringAfterLast('.'),
        title = title,
        body = body,
        otpCode = otp,
        timestampMs = ts,
        wasRedacted = redacted
    )

    // ---------------------------------------------------------------- duplicates

    @Test
    fun theSameMessageWithinTwoSecondsIsADuplicate() {
        val first = item(ts = 10_000L)
        val again = first.copy(id = "other", notificationKey = "other")
        assertTrue(P.isDuplicate(listOf(first), again))
    }

    @Test
    fun justInsideTheWindowIsStillADuplicate() {
        val first = item(ts = 10_000L)
        assertTrue(P.isDuplicate(listOf(first), first.copy(timestampMs = 11_999L)))
    }

    @Test
    fun exactlyTwoSecondsApartIsANewMessage() {
        // the comparison is strict: "within two seconds" excludes two seconds
        val first = item(ts = 10_000L)
        assertFalse(P.isDuplicate(listOf(first), first.copy(timestampMs = 12_000L)))
    }

    @Test
    fun theSameTextFromTwoAppsIsNotADuplicate() {
        val a = item(pkg = "com.telegram", ts = 10_000L)
        val b = item(pkg = "com.whatsapp", ts = 10_000L)
        assertFalse("a mirrored notification is two entries", P.isDuplicate(listOf(a), b))
    }

    @Test
    fun theSameTextWithADifferentTitleIsNotADuplicate() {
        val a = item(title = "Sara", ts = 10_000L)
        assertFalse(P.isDuplicate(listOf(a), item(title = "Ali", ts = 10_000L)))
    }

    @Test
    fun theSameTextWithADifferentBodyIsNotADuplicate() {
        val a = item(body = "hello", ts = 10_000L)
        assertFalse(P.isDuplicate(listOf(a), item(body = "goodbye", ts = 10_000L)))
    }

    @Test
    fun aDifferentNotificationKeyDoesNotMakeItADuplicate() {
        // Android reuses and re-posts; the key is not a stable identity
        val a = item(ts = 10_000L, key = "one")
        assertTrue(P.isDuplicate(listOf(a), a.copy(notificationKey = "two")))
    }

    // ---------------------------------------------------------------- recording

    @Test
    fun recordingPutsTheNewItemOnTheFront() {
        val list = P.record(listOf(item(body = "old", ts = 1_000L)), item(body = "new", ts = 9_000L))
        assertEquals("new", list.first().body)
        assertEquals(2, list.size)
    }

    @Test
    fun aRepostMovesTheExistingEntryUpInsteadOfStacking() {
        val list = P.record(listOf(item(body = "same", ts = 10_000L)), item(body = "same", ts = 11_000L))
        assertEquals("a repost must not appear twice", 1, list.size)
        assertEquals(11_000L, list.first().timestampMs)
    }

    @Test
    fun theCapDropsTheOldestEntry() {
        var list: List<NotificationHistoryItem> = emptyList()
        repeat(5) { list = P.record(list, item(body = "m$it", ts = it * 10_000L), capacity = 3) }
        assertEquals(3, list.size)
        assertEquals("m4", list[0].body)
        assertEquals("m2", list[2].body)
        assertFalse("the two oldest were evicted", list.any { it.body == "m0" || it.body == "m1" })
    }

    @Test
    fun aZeroCapacityRecordsNothing() {
        assertEquals(emptyList<NotificationHistoryItem>(), P.record(emptyList(), item(), capacity = 0))
    }

    @Test
    fun theDefaultCapacityIsEighty() {
        var list: List<NotificationHistoryItem> = emptyList()
        repeat(200) { list = P.record(list, item(body = "m$it", ts = it * 10_000L)) }
        assertEquals(P.DEFAULT_CAPACITY, list.size)
    }

    @Test
    fun recordingIsNewestFirst() {
        var list: List<NotificationHistoryItem> = emptyList()
        repeat(10) { list = P.record(list, item(body = "m$it", ts = it * 10_000L)) }
        assertEquals("m9", list.first().body)
        assertEquals("m0", list.last().body)
    }

    // ---------------------------------------------------------------- capacity on load

    @Test
    fun aFileWithTooManyEntriesIsTruncatedKeepingTheFront() {
        val loaded = List(10) { item(body = "m$it", ts = it * 1_000L) }
        val kept = P.enforceCapacity(loaded, 4)
        assertEquals(4, kept.size)
        assertEquals("the newest four survive", "m0", kept.first().body)
    }

    @Test
    fun aZeroCapacityOnLoadKeepsNothing() {
        assertEquals(emptyList<NotificationHistoryItem>(), P.enforceCapacity(List(3) { item() }, 0))
    }

    // ---------------------------------------------------------------- delete and clear

    @Test
    fun deletingByIdRemovesExactlyOne() {
        val a = item(); val b = item()
        assertEquals(listOf(b), P.delete(listOf(a, b), a.id))
    }

    @Test
    fun deletingAnEvictedEntryIsNotAnError() {
        // the trash button must not start throwing once the cap has recycled the id
        val list = listOf(item(), item())
        assertEquals(list, P.delete(list, "an-id-that-was-already-evicted"))
    }

    @Test
    fun removingAnAppLeavesTheOthersAlone() {
        val list = listOf(
            item(pkg = "com.telegram"), item(pkg = "com.bank"), item(pkg = "com.telegram")
        )
        val kept = P.removePackage(list, "com.telegram")
        assertEquals(1, kept.size)
        assertEquals("com.bank", kept.first().packageName)
    }

    // ---------------------------------------------------------------- retention

    @Test
    fun pruningKeepsEverythingInsideTheWindow() {
        val now = 3_600_000L
        val list = listOf(item(ts = now - 1_000L), item(ts = now - 1_800_000L))
        assertEquals(2, P.prune(list, now, 3_600_000L).size)
    }

    @Test
    fun pruningDropsWhatFellOut() {
        val now = 10_000_000L
        val old = item(ts = now - 8_000_000L)
        val fresh = item(ts = now - 1_000L)
        assertEquals(listOf(fresh), P.prune(listOf(old, fresh), now, 3_600_000L))
    }

    @Test
    fun theBoundaryItselfIsKept() {
        // "the last hour" should include the thing that happened exactly an hour ago
        val now = 3_600_000L
        val exactly = item(ts = 0L)
        assertEquals(1, P.prune(listOf(exactly), now, 3_600_000L).size)
    }

    @Test
    fun aZeroRetentionClearsEverything() {
        val list = List(5) { item(ts = it.toLong()) }
        assertEquals(emptyList<NotificationHistoryItem>(), P.prune(list, 10_000L, 0L))
        assertEquals(emptyList<NotificationHistoryItem>(), P.prune(list, 10_000L, -1L))
    }

    @Test
    fun pruningAnEmptyListIsEmpty() {
        assertEquals(emptyList<NotificationHistoryItem>(), P.prune(emptyList(), 1_000L, 60_000L))
    }

    @Test
    fun prunePreservesOrder() {
        val now = 100_000L
        val list = listOf(item(body = "a", ts = 99_000L), item(body = "b", ts = 98_000L), item(body = "c", ts = 97_000L))
        assertEquals(listOf("a", "b", "c"), P.prune(list, now, 10_000L).map { it.body })
    }

    // ---------------------------------------------------------------- openability

    @Test
    fun liveNotificationsBecomeOpenable() {
        val list = listOf(item(key = "live"), item(key = "gone"))
        val updated = P.updateOpenability(list, setOf("live"))
        assertTrue(updated[0].canOpen)
        assertFalse(updated[1].canOpen)
    }

    @Test
    fun everythingRestoredFromDiskStartsClosed() {
        // a history entry that was openable when written is not openable after a reboot
        val list = List(3) { item(key = "k$it") }
        assertTrue(P.updateOpenability(list, emptySet()).none { it.canOpen })
    }

    // ---------------------------------------------------------------- privacy rewrite

    @Test
    fun redactingDropsEveryPieceOfContent() {
        val list = listOf(item(title = "Sara", body = "the code is 482913", otp = "482913"))
        val redacted = P.redactAll(list).first()
        assertNull(redacted.title)
        assertNull("an OTP must not survive the privacy switch", redacted.body)
        assertNull(redacted.otpCode)
        assertTrue(redacted.wasRedacted)
    }

    @Test
    fun redactingKeepsIdentityAndTime() {
        val original = item(pkg = "com.bank", ts = 12_345L, key = "k1")
        val redacted = P.redactAll(listOf(original)).first()
        assertEquals(original.id, redacted.id)
        assertEquals("com.bank", redacted.packageName)
        assertEquals(12_345L, redacted.timestampMs)
        assertEquals("k1", redacted.notificationKey)
    }

    @Test
    fun redactingTwiceIsIdempotent() {
        val once = P.redactAll(List(3) { item(body = "secret") })
        assertEquals(once, P.redactAll(once))
    }

    @Test
    fun anOtpIsTheWholePointOfTheRewrite() {
        // the single most damaging thing a history file can leak
        val withOtp = item(body = "کد تایید ۵۴۸۲۱۹", otp = "548219")
        val stored = P.redactAll(listOf(withOtp)).first()
        val everythingLeft = (stored.title ?: "") + (stored.body ?: "") + (stored.otpCode ?: "")
        assertFalse(everythingLeft.contains("548219"))
    }

    // ---------------------------------------------------------------- the screen's queries

    @Test
    fun countingPerApp() {
        val list = listOf(item(pkg = "a"), item(pkg = "b"), item(pkg = "a"))
        assertEquals(2, P.countForPackage(list, "a"))
        assertEquals(0, P.countForPackage(list, "c"))
    }

    @Test
    fun theFilterRowIsInRecencyOrder() {
        val list = listOf(item(pkg = "telegram"), item(pkg = "bank"), item(pkg = "telegram"))
        assertEquals(listOf("telegram", "bank"), P.distinctPackages(list))
    }

    @Test
    fun splittingByDaySeparatesTodayFromEarlier() {
        val day = 86_400_000L
        val now = day * 10 + 5_000L
        val list = listOf(
            item(body = "today", ts = day * 10 + 1_000L),
            item(body = "yesterday", ts = day * 9 + 1_000L)
        )
        val (today, earlier) = P.splitByDay(list, now, day)
        assertEquals(listOf("today"), today.map { it.body })
        assertEquals(listOf("yesterday"), earlier.map { it.body })
    }

    @Test
    fun aMidnightNotificationBelongsToTheNewDay() {
        val day = 86_400_000L
        val now = day * 10 + 5_000L
        val midnight = item(body = "midnight", ts = day * 10)
        val lastNight = item(body = "last-night", ts = day * 10 - 1L)
        val (today, earlier) = P.splitByDay(listOf(midnight, lastNight), now, day)
        assertEquals(listOf("midnight"), today.map { it.body })
        assertEquals(listOf("last-night"), earlier.map { it.body })
    }

    @Test
    fun splittingWithAUsableDayLengthIsHarmless() {
        val list = listOf(item(ts = 10L))
        val (today, earlier) = P.splitByDay(list, 100L, 0L)
        assertEquals("an impossible day length must not divide by zero", 1, today.size)
        assertTrue(earlier.isEmpty())
    }
}
