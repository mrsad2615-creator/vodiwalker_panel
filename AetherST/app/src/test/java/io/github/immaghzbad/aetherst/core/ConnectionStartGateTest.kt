package io.github.immaghzbad.aetherst.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStartGateTest {
    @Test
    fun cancelledStartReleasesItsClaimAndAllowsTheNextAttempt() = runTest {
        val gate = ConnectionStartGate()
        val firstAttempt = 101L
        val secondAttempt = 202L
        val entered = CompletableDeferred<Unit>()

        assertTrue(gate.tryAcquire(firstAttempt))
        assertFalse(gate.tryAcquire(secondAttempt))
        val start = launch {
            gate.runClaimed(firstAttempt) {
                entered.complete(Unit)
                awaitCancellation()
            }
        }

        entered.await()
        assertEquals(firstAttempt, gate.ownerAttempt())
        start.cancelAndJoin()

        assertEquals(0L, gate.ownerAttempt())
        assertTrue(gate.tryAcquire(secondAttempt))
        assertFalse("a stale completion must not clear the new owner's gate", gate.release(firstAttempt))
        assertEquals(secondAttempt, gate.ownerAttempt())
        assertTrue(gate.release(secondAttempt))
    }

    @Test
    fun normalReturnAlsoReleasesTheAttemptGate() = runTest {
        val gate = ConnectionStartGate()
        val attemptId = 303L

        assertTrue(gate.tryAcquire(attemptId))
        val result = gate.runClaimed(attemptId) { "done" }

        assertEquals("done", result)
        assertEquals(0L, gate.ownerAttempt())
        assertFalse(gate.isOwned)
    }

    @Test
    fun stopCanCancelAndDrainTheCoroutineThatOwnsStartup() = runTest {
        val gate = ConnectionStartGate()
        val attemptId = 404L
        val entered = CompletableDeferred<Unit>()
        val start = launch(start = CoroutineStart.LAZY) {
            gate.runClaimed(attemptId) {
                entered.complete(Unit)
                awaitCancellation()
            }
        }

        assertTrue(gate.tryAcquire(attemptId, start))
        assertEquals(start, gate.ownerJob())
        start.start()
        entered.await()

        gate.ownerJob()?.cancel()
        start.join()

        assertEquals(0L, gate.ownerAttempt())
        assertEquals(null, gate.ownerJob())
        assertFalse(gate.isOwned)
    }
}
