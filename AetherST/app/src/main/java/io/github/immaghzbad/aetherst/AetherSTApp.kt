package io.github.immaghzbad.aetherst

import android.app.Application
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
import java.io.PrintWriter
import java.io.StringWriter

@Keep
class AetherSTApp : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CrashGuard.handler)

    override fun onCreate() {
        super.onCreate()
        setupCrashHandler()
        observeStatusForWidgets()
        // Instant connect: have the tunnel core (and its MASQUE session) ready before the user swipes.
        // The first attempt goes out at once; the network is not always up this early after a boot,
        // so a second one follows shortly (the controller also re-arms on every network callback).
        applicationScope.launch {
            runCatching { ConnectionController.getInstance(this@AetherSTApp).preWarm() }
            kotlinx.coroutines.delay(4_000L)
            runCatching { ConnectionController.getInstance(this@AetherSTApp).preWarm() }
        }
        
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

    private fun setupCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                val pw = PrintWriter(sw)
                throwable.printStackTrace(pw)
                val stackTrace = sw.toString()
                val crashLog = "Thread: ${thread.name}\n\nException: ${throwable.localizedMessage}\n\nStack Trace:\n$stackTrace"
                val file = File(cacheDir, "last_crash.log")
                file.writeText(crashLog)
                // The in-app log gets it too (written synchronously: the process is about to end), so the next
                // launch shows the crash in the exported log even when the crash screen is dismissed.
                runCatching {
                    LogRepository.e("[Crash] uncaught ${throwable::class.java.name} on ${thread.name}: ${throwable.localizedMessage}")
                    LogRepository.e("[Crash] " + throwable.stackTrace?.take(12)?.joinToString(" | ") { "${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" })
                    LogRepository.flushSync()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}
