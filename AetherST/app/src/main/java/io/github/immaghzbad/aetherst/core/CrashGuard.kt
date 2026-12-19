package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.data.LogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The scope every long-lived owner (controller, VPN service, scout, app) launches its work in, and the scope
 * that must outlive all of them: a coroutine that throws is logged and recorded instead of taking the process
 * down. A VPN app has no user action to retry from — a dead process means a torn-down tunnel and a core left
 * running — so background failures are contained here and surfaced in the log.
 *
 * [scope] is also what a late teardown runs on (the stop after `onRevoke`, after `onDestroy`): those must
 * complete even when the service's own scope is already cancelled.
 */
object CrashGuard {
    /** The latest contained failure, for the dashboard's diagnostics. */
    @Volatile
    var lastContained: String? = null
        private set

    val handler = CoroutineExceptionHandler { _, e ->
        if (e is CancellationException) return@CoroutineExceptionHandler
        lastContained = "${e::class.java.simpleName}: ${e.localizedMessage ?: "no message"}"
        runCatching {
            LogRepository.e("[CrashGuard] a background task failed and was contained (the app stays up): ${e::class.java.name}: ${e.localizedMessage}")
            val where = e.stackTrace?.firstOrNull()?.let { " at ${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" } ?: ""
            LogRepository.e("[CrashGuard] $where")
        }
    }

    /** Outlives the service and the activity. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + handler)

    /** A fresh, contained scope for an owner that cancels its own work (service, controller, scout). */
    fun ownedScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + handler)

    /** Runs a block that must never throw past this point, logging instead. */
    fun <T> guard(label: String, block: () -> T): T? {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            lastContained = "${e::class.java.simpleName}: ${e.localizedMessage ?: "no message"}"
            runCatching { LogRepository.e("[CrashGuard] $label: ${e::class.java.name}: ${e.localizedMessage}") }
            null
        }
    }

    /** Same for a suspend block (a status collector must survive one bad status). */
    suspend fun <T> guardSuspend(label: String, block: suspend () -> T): T? {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            lastContained = "${e::class.java.simpleName}: ${e.localizedMessage ?: "no message"}"
            runCatching { LogRepository.e("[CrashGuard] $label: ${e::class.java.name}: ${e.localizedMessage}") }
            null
        }
    }
}
