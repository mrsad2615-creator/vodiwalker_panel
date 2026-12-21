package com.dynova.data

import android.content.Context
import android.provider.Settings
import androidx.core.util.AtomicFile
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.TimerMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Persisted checkpoint; only one local timer exists in the current engine. */
data class TimerCheckpoint(val timer: IslandActivity.Timer, val bootCount: Int, val capturedElapsedMs: Long)

interface TimerCheckpointStore {
    suspend fun read(): TimerCheckpoint?
    suspend fun write(checkpoint: TimerCheckpoint?)
}

/** A per-device elapsedRealtime checkpoint; intentionally excluded from backup/transfer. */
class LocalTimerCheckpointStore(context: Context) : TimerCheckpointStore {
    private val atomicFile = AtomicFile(File(context.applicationContext.noBackupFilesDir, "active_timer_v1.json"))

    override suspend fun read(): TimerCheckpoint? = withContext(Dispatchers.IO) {
        if (!atomicFile.baseFile.exists() && !File(atomicFile.baseFile.path + ".bak").exists()) return@withContext null
        val json = JSONObject(atomicFile.readFully().toString(Charsets.UTF_8))
        require(json.getInt("schema") == 1) { "Unsupported timer checkpoint version" }
        val timer = IslandActivity.Timer(
            timerId = json.getString("id").also { require(it.isNotBlank() && it.length <= 128) },
            mode = TimerMode.valueOf(json.getString("mode")),
            label = json.optString("label", "").take(256).takeIf { it.isNotBlank() },
            totalDurationMs = json.getLong("total").also { require(it >= 0) },
            targetElapsedMs = json.getLong("target").also { require(it >= 0) },
            startElapsedMs = json.getLong("start").also { require(it >= 0) },
            accumulatedMs = json.getLong("accumulated").also { require(it >= 0) },
            isRunning = json.getBoolean("running"),
            isFinished = json.getBoolean("finished"),
            isFinishingSoon = json.getBoolean("finishingSoon")
        )
        require(!(timer.isRunning && timer.isFinished)) { "Invalid timer state" }
        if (timer.mode == TimerMode.COUNTDOWN) require(timer.totalDurationMs > 0 && timer.accumulatedMs <= timer.totalDurationMs)
        TimerCheckpoint(timer, json.getInt("boot"), json.getLong("captured").also { require(it >= 0) })
    }

    override suspend fun write(checkpoint: TimerCheckpoint?) = withContext(Dispatchers.IO) {
        if (checkpoint == null) {
            atomicFile.delete()
            if (atomicFile.baseFile.exists() || File(atomicFile.baseFile.path + ".new").exists() || File(atomicFile.baseFile.path + ".bak").exists()) {
                throw java.io.IOException("Unable to clear timer checkpoint")
            }
            return@withContext
        }
        val t = checkpoint.timer
        val json = JSONObject().apply {
            put("schema", 1); put("id", t.timerId); put("mode", t.mode.name); put("label", t.label.orEmpty())
            put("total", t.totalDurationMs); put("target", t.targetElapsedMs); put("start", t.startElapsedMs)
            put("accumulated", t.accumulatedMs); put("running", t.isRunning); put("finished", t.isFinished)
            put("finishingSoon", t.isFinishingSoon); put("boot", checkpoint.bootCount); put("captured", checkpoint.capturedElapsedMs)
        }
        val stream = atomicFile.startWrite()
        try {
            stream.write(json.toString().toByteArray(Charsets.UTF_8))
            atomicFile.finishWrite(stream)
        } catch (e: Exception) {
            atomicFile.failWrite(stream)
            throw e
        }
    }
}

fun androidBootCount(context: Context): Int = runCatching {
    Settings.Global.getInt(context.applicationContext.contentResolver, Settings.Global.BOOT_COUNT)
}.getOrDefault(-1)

/** Reuses monotonic targets only within the same known boot. Across boots, recover paused. */
fun recoverTimerCheckpoint(checkpoint: TimerCheckpoint, currentBootCount: Int, nowElapsedMs: Long): IslandActivity.Timer {
    val t = checkpoint.timer
    val sameBoot = checkpoint.bootCount >= 0 && checkpoint.bootCount == currentBootCount && nowElapsedMs >= checkpoint.capturedElapsedMs
    if (sameBoot) return t
    if (!t.isRunning) return t.copy(startElapsedMs = nowElapsedMs,
        targetElapsedMs = if (t.mode == TimerMode.COUNTDOWN) nowElapsedMs + t.accumulatedMs else 0L)
    val captured = checkpoint.capturedElapsedMs
    return when (t.mode) {
        TimerMode.COUNTDOWN -> {
            val remaining = (t.targetElapsedMs - captured).coerceIn(0L, t.totalDurationMs)
            t.copy(isRunning = false, isFinished = remaining == 0L, isFinishingSoon = remaining <= 15_000L,
                accumulatedMs = remaining, startElapsedMs = nowElapsedMs, targetElapsedMs = nowElapsedMs + remaining)
        }
        TimerMode.STOPWATCH -> {
            val elapsed = t.accumulatedMs + (captured - t.startElapsedMs).coerceAtLeast(0L)
            t.copy(isRunning = false, accumulatedMs = elapsed, startElapsedMs = nowElapsedMs, targetElapsedMs = 0L)
        }
    }
}
