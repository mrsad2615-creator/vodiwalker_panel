package com.hadaf.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hadaf.app.data.BackupCrypto
import com.hadaf.app.data.BackupFormat
import com.hadaf.app.data.HistoryStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    @Before fun clean() { context.deleteDatabase("hadaf.db") }
    @After fun cleanup() { context.deleteDatabase("hadaf.db") }
    @Test fun migrationKeepsV1DataAndAssignsStableId() {
        context.openOrCreateDatabase("hadaf.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE session (id INTEGER PRIMARY KEY, lab TEXT NOT NULL, elapsed_ms INTEGER NOT NULL, correct INTEGER, total INTEGER, detail TEXT NOT NULL, created_at INTEGER NOT NULL)")
            db.execSQL("INSERT INTO session (lab,elapsed_ms,correct,total,detail,created_at) VALUES ('VISION',1250,4,5,'',1000)")
            db.version = 1
        }
        val store = HistoryStore(context)
        val migrated = store.all().single()
        assertEquals("VISION", migrated.lab); assertEquals(4, migrated.correct)
        assertTrue(migrated.recordId.isNotEmpty())
        store.close()
        val reopened = HistoryStore(context)
        assertEquals(migrated.recordId, reopened.all().single().recordId)
        reopened.close()
    }
    @Test fun encryptedBackupRoundTripAndDuplicateMerge() {
        val store = HistoryStore(context)
        store.save("VISION", 1000, 3, 5, "")
        store.save("TYPE", 2000, null, null, "WPM: 20")
        val original = store.all()
        val password = "strong unique phrase".toCharArray()
        val decoded = BackupFormat.decode(BackupCrypto.decrypt(BackupCrypto.encrypt(BackupFormat.encode(original), password), password))
        assertEquals(original, decoded)
        assertEquals(0, store.merge(decoded))
        store.close(); context.deleteDatabase("hadaf.db")
        val restored = HistoryStore(context)
        assertEquals(2, restored.merge(decoded)); assertEquals(original.toSet(), restored.all().toSet())
        assertEquals(0, restored.merge(decoded)); restored.close()
    }
    @Test fun malformedBackupDoesNotModifyDatabase() {
        val store = HistoryStore(context); store.save("BRAIN", 2000, 1, 2, "")
        try {
            BackupFormat.decode("{\"version\":1,\"sessions\":[{\"id\":\"bad\"}]}".toByteArray())
            fail("invalid record accepted")
        } catch (_: Exception) { }
        assertEquals(1, store.all().size); store.close()
    }
}
