package com.dynova.testing

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.dynova.data.NotificationHistoryStore
import com.dynova.domain.model.NotificationHistoryItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class NotificationHistoryIntegrityTests {
    private lateinit var context: Context
    private lateinit var file: File
    private lateinit var cancelledScope: CoroutineScope

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        file = File(context.filesDir, "notification_history_v2.json")
        listOf(file, File(file.path + ".new"), File(file.path + ".bak")).forEach { it.deleteRecursively() }
        // Deliberately prevent background initialization to reproduce a mutation arriving first.
        cancelledScope = CoroutineScope(Job().apply { cancel() } + Dispatchers.IO)
    }
    @After fun cleanup() {
        cancelledScope.cancel()
        listOf(file, File(file.path + ".new"), File(file.path + ".bak")).forEach { it.deleteRecursively() }
    }
    private fun item(id: String, time: Long) = NotificationHistoryItem(
        id = id, notificationKey = id, packageName = "example.app", appName = "Example",
        title = id, body = "body", timestampMs = time, wasRedacted = false
    )
    private fun oldHistory() {
        file.writeText("""[{"id":"old","key":"old","pkg":"example.app","app":"Example","title":"old","body":"body","otp":"","ts":1000,"redacted":false}]""")
    }

    @Test fun recordBeforeInitialLoaderPreservesExistingHistory() = runBlocking {
        oldHistory()
        val store = NotificationHistoryStore(context, cancelledScope)
        store.record(item("new", 5000))
        assertEquals(listOf("new", "old"), store.items.value.map { it.id })
        val array = JSONArray(file.readText())
        assertEquals(2, array.length())
        assertEquals("old", array.getJSONObject(1).getString("id"))
    }

    @Test fun deleteBeforeInitialLoaderPreservesOtherEntries() = runBlocking {
        oldHistory()
        val store = NotificationHistoryStore(context, cancelledScope)
        store.deleteById("unrelated")
        assertEquals(listOf("old"), store.items.value.map { it.id })
        assertEquals(1, JSONArray(file.readText()).length())
    }

    @Test fun damagedHistoryIsNotOverwrittenByNewRecord() = runBlocking {
        file.writeText("{invalid")
        val store = NotificationHistoryStore(context, cancelledScope)
        val failure = runCatching { store.record(item("new", 5000)) }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals("{invalid", file.readText())
        assertTrue(store.items.value.isEmpty())
    }

    @Test fun explicitClearDeletesOriginalAndIncompleteAtomicWrite() = runBlocking {
        oldHistory()
        File(file.path + ".new").writeText("incomplete")
        val store = NotificationHistoryStore(context, cancelledScope)
        store.clearAll()
        assertFalse(file.exists())
        assertFalse(File(file.path + ".new").exists())
        store.record(item("new", 5000))
        assertEquals(listOf("new"), store.items.value.map { it.id })
    }

    @Test fun staleIncompleteWriteDoesNotReplaceCommittedHistory() = runBlocking {
        oldHistory()
        File(file.path + ".new").writeText("incomplete")
        val store = NotificationHistoryStore(context, cancelledScope)
        store.record(item("new", 5000))
        assertEquals(listOf("new", "old"), store.items.value.map { it.id })
        assertEquals(2, JSONArray(file.readText()).length())
    }
    @Test fun damagedHistoryReportsErrorAndRetryPreservesData() = runBlocking {
        file.writeText("{broken")
        val store = NotificationHistoryStore(context, cancelledScope)
        assertNotNull(runCatching { store.retryLoad() }.exceptionOrNull())
        assertEquals(com.dynova.domain.repository.HistoryStorageStatus.ERROR, store.status.value)
        assertEquals("{broken", file.readText())
        oldHistory()
        store.retryLoad()
        assertEquals(com.dynova.domain.repository.HistoryStorageStatus.READY, store.status.value)
        assertEquals("old", store.items.value.single().id)
    }

    @Test fun explicitClearAfterErrorResetsHealth() = runBlocking {
        file.writeText("{broken")
        val store = NotificationHistoryStore(context, cancelledScope)
        runCatching { store.retryLoad() }
        assertEquals(com.dynova.domain.repository.HistoryStorageStatus.ERROR, store.status.value)
        store.clearAll()
        assertEquals(com.dynova.domain.repository.HistoryStorageStatus.READY, store.status.value)
        assertFalse(file.exists())
    }

    @Test fun failedWriteRetryReplaysMutationAndDoesNotReportFalseReady() = runBlocking {
        oldHistory()
        val store = NotificationHistoryStore(context, cancelledScope)
        store.retryLoad()
        // A directory at the atomic temporary-file path deterministically prevents a write.
        val blocked = File(file.path + ".new")
        assertTrue(blocked.mkdir())
        assertNotNull(runCatching { store.record(item("new", 5000)) }.exceptionOrNull())
        assertEquals(com.dynova.domain.repository.HistoryStorageStatus.ERROR, store.status.value)
        assertEquals(listOf("old"), store.items.value.map { it.id })
        assertNotNull(runCatching { store.retryLoad() }.exceptionOrNull())
        assertEquals(com.dynova.domain.repository.HistoryStorageStatus.ERROR, store.status.value)
        assertEquals("old", JSONArray(file.readText()).getJSONObject(0).getString("id"))
        assertTrue(blocked.delete())
        store.retryLoad()
        assertEquals(com.dynova.domain.repository.HistoryStorageStatus.READY, store.status.value)
        assertEquals(listOf("new", "old"), store.items.value.map { it.id })
        val reloaded = NotificationHistoryStore(context, cancelledScope)
        reloaded.retryLoad()
        assertEquals(listOf("new", "old"), reloaded.items.value.map { it.id })
    }

}
