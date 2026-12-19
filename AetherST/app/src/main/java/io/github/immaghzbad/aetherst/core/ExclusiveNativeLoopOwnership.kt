package io.github.immaghzbad.aetherst.core

import java.util.concurrent.atomic.AtomicLong

/**
 * The HEV JNI start/stop API controls one process-wide native event loop, not an instance-scoped handle.
 * Keep its ownership token separate from each Kotlin engine so a replacement cannot overlap a loop that is
 * still draining after its service or startup attempt was superseded.
 */
internal class ExclusiveNativeLoopOwnership {
    private val nextToken = AtomicLong(0L)
    private val ownerToken = AtomicLong(0L)

    fun tryAcquire(): Long? {
        val token = nextToken.incrementAndGet()
        return token.takeIf { it != 0L && ownerToken.compareAndSet(0L, it) }
    }

    fun isOwnedBy(token: Long): Boolean = token != 0L && ownerToken.get() == token

    fun release(token: Long): Boolean =
        token != 0L && ownerToken.compareAndSet(token, 0L)
}
