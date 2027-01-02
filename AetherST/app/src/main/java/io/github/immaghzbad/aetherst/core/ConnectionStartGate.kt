package io.github.immaghzbad.aetherst.core

import kotlinx.coroutines.Job

/** Tracks the one controller start attempt that owns startup/teardown until its coroutine actually exits. */
internal class ConnectionStartGate {
    private val lock = Any()
    private var owner = 0L
    private var ownerJob: Job? = null
    private var acquiredAtMs = 0L

    fun ownerAttempt(): Long = synchronized(lock) { owner }

    /** The coroutine which owns startup, so stop can cancel and drain it before tearing resources down. */
    fun ownerJob(): Job? = synchronized(lock) { if (owner == 0L) null else ownerJob }

    val isOwned: Boolean get() = ownerAttempt() != 0L

    fun ownerElapsedMs(nowMs: Long = System.currentTimeMillis()): Long = synchronized(lock) {
        if (owner == 0L) 0L else (nowMs - acquiredAtMs).coerceAtLeast(0L)
    }

    fun tryAcquire(attemptId: Long, job: Job? = null): Boolean = synchronized(lock) {
        if (attemptId <= 0L || owner != 0L) return@synchronized false
        owner = attemptId
        ownerJob = job
        acquiredAtMs = System.currentTimeMillis()
        true
    }

    /** A stale attempt can never release a later attempt's claim. */
    fun release(attemptId: Long): Boolean = synchronized(lock) {
        if (attemptId <= 0L || owner != attemptId) return@synchronized false
        owner = 0L
        ownerJob = null
        acquiredAtMs = 0L
        true
    }

    /** Release the claim on every exit path, including coroutine cancellation and early return. */
    suspend fun <T> runClaimed(attemptId: Long, action: suspend () -> T): T {
        check(ownerAttempt() == attemptId) { "start attempt $attemptId does not own the controller start gate" }
        try {
            return action()
        } finally {
            release(attemptId)
        }
    }
}
