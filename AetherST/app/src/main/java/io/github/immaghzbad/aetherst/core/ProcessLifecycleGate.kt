package io.github.immaghzbad.aetherst.core

/**
 * Serializes a child-process spawn with stop invalidation and reaping. In particular, stop must not take its
 * process snapshot between ProcessBuilder.start() beginning and the child being registered.
 */
internal class ProcessLifecycleGate {
    private val monitor = Any()

    fun <T> startIfCurrent(isCurrent: () -> Boolean, start: () -> T, register: (T) -> Unit): T? =
        synchronized(monitor) {
            if (!isCurrent()) return@synchronized null
            start().also(register)
        }

    fun <T> withLock(block: () -> T): T = synchronized(monitor) { block() }
}
