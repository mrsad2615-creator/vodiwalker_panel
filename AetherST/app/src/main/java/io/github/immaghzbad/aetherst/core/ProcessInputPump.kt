package io.github.immaghzbad.aetherst.core

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Optional stdin pump for cores that may ask the user for an interactive login code. */
internal object ProcessInputPump {
    private const val EMPTY_INPUT_RETRY_MS = 100L

    /** No provider means the core has no interactive input; do not create an idle polling coroutine. */
    fun start(
        scope: CoroutineScope,
        inputProvider: (suspend () -> String)?,
        outputStream: () -> OutputStream,
        onSent: (String) -> Unit,
        onFailure: (Exception) -> Unit,
    ): Job? {
        val provider = inputProvider ?: return null
        return scope.launch {
            try {
                val writer = BufferedWriter(OutputStreamWriter(outputStream()))
                try {
                    while (isActive) {
                        val text = provider()
                        if (text.isNotEmpty()) {
                            writer.write(text)
                            writer.newLine()
                            writer.flush()
                            onSent(text)
                        } else {
                            // An empty response is not a message. Back off in case a provider returns it
                            // synchronously instead of suspending while waiting for user input.
                            delay(EMPTY_INPUT_RETRY_MS)
                        }
                    }
                } finally {
                    runCatching { writer.close() }
                }
            } catch (_: CancellationException) {
                // The process or its parent runner is shutting down.
            } catch (exception: Exception) {
                if (currentCoroutineContext().isActive) onFailure(exception)
            }
        }
    }
}
