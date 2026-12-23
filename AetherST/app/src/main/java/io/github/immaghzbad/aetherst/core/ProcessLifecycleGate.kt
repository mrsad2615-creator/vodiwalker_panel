package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus

/** Observable lifecycle facts used to decide whether a runner still owns local listeners. */
internal data class ProcessOwnershipSnapshot(
    val attemptId: Long,
    val status: ConnectionStatus,
    val processStartPending: Boolean,
    val runnerJobActive: Boolean,
    val processAlive: Boolean,
    val socksPort: Int,
    val httpPort: Int,
) {
    val ownsPorts: Boolean
        get() = processStartPending || runnerJobActive || processAlive

    val canStart: Boolean
        get() = !processStartPending && !runnerJobActive && !processAlive

    val ownedPorts: List<Int>
        get() = if (ownsPorts) listOf(socksPort, httpPort).filter { it in 1..65_535 }.distinct() else emptyList()

    fun logDescription(): String =
        "attempt=$attemptId status=$status spawnPending=$processStartPending runnerJobActive=$runnerJobActive " +
            "processAlive=$processAlive socks=$socksPort http=$httpPort"
}

/**
 * Serializes child-process spawn with controller/runner invalidation and reaping. Stop must not take its process
 * snapshot between ProcessBuilder.start() beginning and the child being registered, and controller invalidation must
 * not pass the final start check before that in-flight spawn settles.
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
