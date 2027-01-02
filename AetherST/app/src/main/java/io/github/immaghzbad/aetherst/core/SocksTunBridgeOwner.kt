package io.github.immaghzbad.aetherst.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Identifies one bridge session across VPN service recreation and asynchronous teardown. */
internal data class SocksTunBridgeOwnerToken(
    val serviceInstanceId: Int,
    val commandId: Long,
    val attemptId: Long,
    val ownerGeneration: Long,
)

/**
 * The SOCKS bridge owns blocking packet workers rather than a process-wide native loop. Keep one process-wide owner
 * so a replacement service cannot start a second bridge while an older service is still draining its workers.
 */
internal object SocksTunBridgeOwner {
    private data class Entry(
        val bridge: SocksTunBridge,
        val token: SocksTunBridgeOwnerToken,
    )

    private val mutex = Mutex()
    private var entry: Entry? = null

    suspend fun start(
        bridge: SocksTunBridge,
        token: SocksTunBridgeOwnerToken,
        isCurrent: () -> Boolean,
    ): Boolean = mutex.withLock {
        val previous = entry
        if (previous != null && previous.bridge !== bridge) {
            if (!previous.bridge.stopAndAwait()) {
                // This object has not started yet. Mark it stopped without replacing the undrained owner.
                bridge.stopAndAwait()
                return@withLock false
            }
            if (entry === previous) entry = null
        }

        if (!isCurrent()) {
            bridge.stopAndAwait()
            return@withLock false
        }

        val installed = Entry(bridge, token)
        entry = installed
        bridge.start()
        if (isCurrent()) return@withLock true

        val drained = bridge.stopAndAwait()
        if (drained && entry === installed) entry = null
        false
    }

    /** Drain the named bridge and/or an owner belonging to the supplied token; never stop a newer service's owner. */
    suspend fun stop(
        bridge: SocksTunBridge?,
        token: SocksTunBridgeOwnerToken?,
        timeoutMs: Long = 3_000L,
    ): Boolean = mutex.withLock {
        val current = entry
        val targets = linkedSetOf<SocksTunBridge>()
        if (current != null && token != null && current.token == token) targets += current.bridge
        if (bridge != null) targets += bridge

        var drainedAll = true
        for (target in targets) {
            val drained = target.stopAndAwait(timeoutMs)
            if (!drained) {
                drainedAll = false
            } else if (entry?.bridge === target) {
                entry = null
            }
        }
        drainedAll
    }

    /** Before establishing a new TUN, drain any bridge left by a previous attempt or service instance. */
    suspend fun stopBeforeNewAttempt(
        previousBridge: SocksTunBridge?,
        previousToken: SocksTunBridgeOwnerToken?,
        nextToken: SocksTunBridgeOwnerToken,
        timeoutMs: Long = 3_000L,
    ): Boolean = mutex.withLock {
        val current = entry
        val targets = linkedSetOf<SocksTunBridge>()
        if (current != null && current.token != nextToken) targets += current.bridge
        if (previousBridge != null && previousToken != nextToken) targets += previousBridge

        var drainedAll = true
        for (target in targets) {
            val drained = target.stopAndAwait(timeoutMs)
            if (!drained) {
                drainedAll = false
            } else if (entry?.bridge === target) {
                entry = null
            }
        }
        drainedAll
    }
}
