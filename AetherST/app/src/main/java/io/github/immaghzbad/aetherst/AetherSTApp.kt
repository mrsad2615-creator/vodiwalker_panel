package io.github.immaghzbad.aetherst

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import android.os.Build
import androidx.annotation.Keep
import io.github.immaghzbad.aetherst.core.ConnectionController
import io.github.immaghzbad.aetherst.core.CrashGuard
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.service.AetherWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

@Keep
class AetherSTApp : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CrashGuard.handler)

    override fun onCreate() {
        super.onCreate()
        setupCrashHandler()
        // Before anything binds a port: the cores a crashed or killed app process left behind still hold them.
        CrashGuard.guard("orphan cores") {
            val signalled = io.github.immaghzbad.aetherst.core.CoreOrphans.killOrphanCores(this@AetherSTApp)
            if (signalled > 0) io.github.immaghzbad.aetherst.shared.data.LogRepository.w("[Core] termination requested for $signalled orphan core process(es) from an earlier app process at start")
        }
        observeStatusForWidgets()
        logLastExitReason()
        // Ad and tracker list: loaded from disk and refreshed when stale, at every app start, without user action.
        Thread({
            runCatching {
                val cfg = io.github.immaghzbad.aetherst.shared.data.AetherConfigRepository
                    .getInstance(io.github.immaghzbad.aetherst.platform.getSettings(io.github.immaghzbad.aetherst.platform.PlatformContext(this))).config.value
                io.github.immaghzbad.aetherst.core.AdBlockLists.setEnabled(cfg.adBlockEnabled)
                if (cfg.adBlockEnabled) {
                    io.github.immaghzbad.aetherst.core.AdBlockLists.loadFromDisk(this)
                    if (io.github.immaghzbad.aetherst.core.AdBlockLists.isStale(this)) {
                        io.github.immaghzbad.aetherst.core.AdBlockLists.refresh(this).onFailure {
                            io.github.immaghzbad.aetherst.shared.data.LogRepository.w("[AdBlock] list update failed: ${it.javaClass.simpleName}", "AdBlock")
                        }
                    }
                }
            }
        }, "aetherst-adblock-warmup").apply { isDaemon = true }.start()
        io.github.immaghzbad.aetherst.shared.platform.Bridge.submitLoginCode = { code ->
            ConnectionController.getInstance(this).submitLoginCode(code)
        }
    }

    private fun observeStatusForWidgets() {
        applicationScope.launch {
            ConnectionController.status.collect {
                CrashGuard.guard("widget update") { AetherWidgetProvider.updateAllWidgets(this@AetherSTApp) }
            }
        }
    }

    /**
     * Why the previous app process ended. A Java crash is written by the handler below; a native crash (the
     * tunnel libraries), an ANR or a kill by the system leaves nothing in the app's own log — only here. The user
     * reported "the app jumps out" in Psiphon-only mode (1.18.9 log: four sessions ended with no closing line
     * and no exception); the next log carries the reason.
     */
    private fun logLastExitReason() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        CrashGuard.guard("last exit reason") {
            val am = getSystemService(ActivityManager::class.java) ?: return@guard
            val exits = am.getHistoricalProcessExitReasons(packageName, 0, 2)
            for (e in exits) {
                if (e.timestamp < System.currentTimeMillis() - 48 * 3600_000L) continue
                val reason = when (e.reason) {
                    ApplicationExitInfo.REASON_EXIT_SELF -> "exit by itself"
                    ApplicationExitInfo.REASON_SIGNALED -> "killed by a signal (${e.status})"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "killed for low memory"
                    ApplicationExitInfo.REASON_CRASH -> "Java crash"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash (signal ${e.status})"
                    ApplicationExitInfo.REASON_ANR -> "not responding (ANR)"
                    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to initialize"
                    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission change"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource use"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped by the user"
                    ApplicationExitInfo.REASON_USER_STOPPED -> "stopped with its user"
                    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "a dependency died"
                    ApplicationExitInfo.REASON_OTHER -> "other"
                    else -> "unknown (${e.reason})"
                }
                val at = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(e.timestamp))
                io.github.immaghzbad.aetherst.shared.data.LogRepository.w("[Crash] previous app process ended at $at: $reason; description=${e.description?.take(240) ?: "-"}")
                val trace = runCatching { e.traceInputStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                if (!trace.isNullOrBlank()) {
                    io.github.immaghzbad.aetherst.shared.data.LogRepository.w("[Crash] previous process trace: " + trace.lines().filter { it.isNotBlank() }.take(14).joinToString(" | "))
                }
            }
        }
    }

    private fun setupCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val frames = throwable.stackTrace.take(24).joinToString("\n") {
                    "${it.className}.${it.methodName}#${it.lineNumber}"
                }
                val crashLog = "Thread: ${thread.name}\n\nException: ${throwable.javaClass.name}\n\nStack Trace:\n$frames"
                val file = File(cacheDir, "last_crash.log")
                file.writeText(LogRepository.sanitizeForLog(crashLog))
                // The in-app log gets it too (written synchronously: the process is about to end), so the next
                // launch shows the crash in the exported log even when the crash screen is dismissed.
                runCatching {
                    LogRepository.e("[Crash] uncaught ${throwable::class.java.name} on ${thread.name}; details saved in redacted crash report")
                    LogRepository.e("[Crash] " + throwable.stackTrace?.take(12)?.joinToString(" | ") { "${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" })
                    LogRepository.flushSync()
                }
            } catch (e: Exception) {
                // Never print the failure's stack or message: they can echo configuration. The class is enough.
                System.err.println("[Crash] crash report could not be written: ${e.javaClass.name}")
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}
