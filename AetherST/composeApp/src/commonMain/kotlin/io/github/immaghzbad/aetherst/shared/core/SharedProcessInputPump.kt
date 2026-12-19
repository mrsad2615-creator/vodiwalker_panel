package io.github.immaghzbad.aetherst.shared.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Optional, bounded-CPU stdin pump shared by the desktop process runner. */
object SharedProcessInputPump {
    private const val EMPTY_INPUT_BACKOFF_MS = 100L

    /** A missing provider means non-interactive core; empty replies are backed off rather than polled in a tight loop. */
    fun start(
        scope: CoroutineScope,
        inputProvider: (suspend () -> String)?,
        writeInput: suspend (String) -> Unit,
        onSent: (String) -> Unit = {},
        onFailure: (Exception) -> Unit = {},
    ): Job? {
        val provider = inputProvider ?: return null
        return scope.launch {
            try {
                while (isActive) {
                    val text = provider()
                    if (text.isEmpty()) {
                        delay(EMPTY_INPUT_BACKOFF_MS)
                        continue
                    }
                    writeInput(text)
                    onSent(text)
                }
            } catch (_: CancellationException) {
                // The process or its parent runner is shutting down.
            } catch (exception: Exception) {
                if (currentCoroutineContext().isActive) onFailure(exception)
            }
        }
    }
}
