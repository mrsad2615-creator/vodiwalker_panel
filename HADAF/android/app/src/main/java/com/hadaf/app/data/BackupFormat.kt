package com.hadaf.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Strictly validate the whole document before touching the database. */
object BackupFormat {
    fun encode(entries: List<HistoryStore.Entry>): ByteArray {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(JSONObject().put("id", e.recordId).put("lab", e.lab).put("elapsed", e.elapsedMs)
                .put("correct", e.correct ?: JSONObject.NULL).put("total", e.total ?: JSONObject.NULL)
                .put("detail", e.detail).put("created", e.createdAt))
        }
        return JSONObject().put("version", 1).put("sessions", array).toString().toByteArray(Charsets.UTF_8)
    }
    fun decode(data: ByteArray): List<HistoryStore.Entry> {
        require(data.size <= BackupCrypto.maxBytes)
        val root = JSONObject(data.toString(Charsets.UTF_8))
        require(root.getInt("version") == 1)
        val array = root.getJSONArray("sessions")
        require(array.length() <= 50_000)
        val ids = HashSet<String>()
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val id = o.getString("id")
            require(UUID.fromString(id).toString() == id && ids.add(id))
            val lab = o.getString("lab"); require(lab in setOf("VISION", "TYPE", "READ", "BRAIN"))
            val elapsed = o.getLong("elapsed"); val created = o.getLong("created")
            require(elapsed >= 0 && created >= 0)
            val correct = if (o.isNull("correct")) null else o.getInt("correct")
            val total = if (o.isNull("total")) null else o.getInt("total")
            require((correct == null && total == null) || (correct != null && total != null && total > 0 && correct in 0..total))
            val detail = o.getString("detail"); require(detail.length <= 2000)
            HistoryStore.Entry(id, lab, elapsed, correct, total, detail, created)
        }
    }
}
