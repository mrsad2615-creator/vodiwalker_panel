package com.hadaf.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Stores completed, local task records only. No analytics or network access. */
class HistoryStore(context: Context) : SQLiteOpenHelper(context, "hadaf.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE session (id INTEGER PRIMARY KEY, lab TEXT NOT NULL, elapsed_ms INTEGER NOT NULL, correct INTEGER, total INTEGER, detail TEXT NOT NULL, created_at INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("No migration defined from $oldVersion to $newVersion")
    }
    fun save(lab: String, elapsedMs: Long, correct: Int?, total: Int?, detail: String) {
        require(elapsedMs >= 0)
        val values = ContentValues().apply {
            put("lab", lab); put("elapsed_ms", elapsedMs); put("correct", correct)
            put("total", total); put("detail", detail); put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insertOrThrow("session", null, values)
    }
    data class Entry(val lab: String, val elapsedMs: Long, val correct: Int?, val total: Int?, val detail: String, val createdAt: Long)
    fun latest(): List<Entry> {
        val list = mutableListOf<Entry>()
        readableDatabase.query("session", null, null, null, null, null, "id DESC", "100").use { c ->
            while (c.moveToNext()) list.add(Entry(c.getString(c.getColumnIndexOrThrow("lab")), c.getLong(c.getColumnIndexOrThrow("elapsed_ms")),
                c.getColumnIndexOrThrow("correct").let { if (c.isNull(it)) null else c.getInt(it) },
                c.getColumnIndexOrThrow("total").let { if (c.isNull(it)) null else c.getInt(it) },
                c.getString(c.getColumnIndexOrThrow("detail")), c.getLong(c.getColumnIndexOrThrow("created_at"))))
        }
        return list
    }
}
