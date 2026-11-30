package com.hadaf.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

/** Completed session summaries, stored in the app's private database. */
class HistoryStore(context: Context) : SQLiteOpenHelper(context, "hadaf.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE session (id INTEGER PRIMARY KEY, lab TEXT NOT NULL, elapsed_ms INTEGER NOT NULL, correct INTEGER, total INTEGER, detail TEXT NOT NULL, created_at INTEGER NOT NULL, record_id TEXT NOT NULL UNIQUE)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion != 1 || newVersion != 2) throw IllegalStateException("No migration defined from $oldVersion to $newVersion")
        db.execSQL("ALTER TABLE session ADD COLUMN record_id TEXT")
        db.rawQuery("SELECT id FROM session", null).use { c ->
            while (c.moveToNext()) {
                val values = ContentValues().apply { put("record_id", UUID.randomUUID().toString()) }
                db.update("session", values, "id = ?", arrayOf(c.getLong(0).toString()))
            }
        }
        db.execSQL("CREATE UNIQUE INDEX session_record_id ON session(record_id)")
    }
    data class Entry(val recordId: String, val lab: String, val elapsedMs: Long, val correct: Int?, val total: Int?, val detail: String, val createdAt: Long)
    private fun values(e: Entry) = ContentValues().apply {
        put("record_id", e.recordId); put("lab", e.lab); put("elapsed_ms", e.elapsedMs)
        put("correct", e.correct); put("total", e.total); put("detail", e.detail); put("created_at", e.createdAt)
    }
    fun save(lab: String, elapsedMs: Long, correct: Int?, total: Int?, detail: String) {
        require(elapsedMs >= 0)
        writableDatabase.insertOrThrow("session", null, values(Entry(UUID.randomUUID().toString(), lab, elapsedMs, correct, total, detail, System.currentTimeMillis())))
    }
    private fun read(c: Cursor) = Entry(c.getString(c.getColumnIndexOrThrow("record_id")), c.getString(c.getColumnIndexOrThrow("lab")), c.getLong(c.getColumnIndexOrThrow("elapsed_ms")),
        c.getColumnIndexOrThrow("correct").let { if (c.isNull(it)) null else c.getInt(it) },
        c.getColumnIndexOrThrow("total").let { if (c.isNull(it)) null else c.getInt(it) },
        c.getString(c.getColumnIndexOrThrow("detail")), c.getLong(c.getColumnIndexOrThrow("created_at")))
    private fun query(limit: String?): List<Entry> {
        val list = mutableListOf<Entry>()
        readableDatabase.query("session", null, null, null, null, null, "id DESC", limit).use { c ->
            while (c.moveToNext()) list.add(read(c))
        }
        return list
    }
    fun latest() = query("100")
    fun all() = query(null)
    /** All-or-nothing merge; UUIDs already in this database are left untouched. */
    fun merge(entries: List<Entry>): Int {
        var inserted = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            entries.forEach { entry ->
                if (db.insertWithOnConflict("session", null, values(entry), SQLiteDatabase.CONFLICT_IGNORE) != -1L) inserted++
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return inserted
    }
}
