package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ProcessLifecycleGateTest {
    @Test
    fun stoppedStatusDoesNotReleasePortsWhileTheNativeProcessIsStillAlive() {
        val snapshot = ProcessOwnershipSnapshot(
            attemptId = 8L,
            status = ConnectionStatus.STOPPED,
            processStartPending = false,
            runnerJobActive = false,
            processAlive = true,
            socksPort = 1_829,
            httpPort = 1_929,
        )

        assertTrue(snapshot.ownsPorts)
        assertFalse(snapshot.canStart)
        assertEquals(listOf(1_829, 1_929), snapshot.ownedPorts)
        assertTrue(snapshot.logDescription().contains("processAlive=true"))
        assertTrue(snapshot.logDescription().contains("status=STOPPED"))
    }

    @Test
    fun runnerJobKeepsListenerReservationUntilItsCleanupFinishes() {
        val snapshot = ProcessOwnershipSnapshot(
            attemptId = 8L,
            status = ConnectionStatus.STOPPED,
            processStartPending = false,
            runnerJobActive = true,
            processAlive = false,
            socksPort = 1_829,
            httpPort = 1_929,
        )

        assertTrue(snapshot.ownsPorts)
        assertFalse(snapshot.canStart)
        assertEquals(listOf(1_829, 1_929), snapshot.ownedPorts)
    }

    @Test
    fun portsBecomeReusableOnlyAfterTheChildHasExitedAndTheRunnerJobHasEnded() {
        val snapshot = ProcessOwnershipSnapshot(
            attemptId = 8L,
            status = ConnectionStatus.STOPPED,
            processStartPending = false,
            runnerJobActive = false,
            processAlive = false,
            socksPort = 1_829,
            httpPort = 1_929,
        )

        assertFalse(snapshot.ownsPorts)
        assertTrue(snapshot.canStart)
        assertTrue(snapshot.ownedPorts.isEmpty())
    }

    @Test
    fun stopWaitsForAnInFlightSpawnAndSnapshotsTheRegisteredChild() {
        val gate = ProcessLifecycleGate()
        val attempt = AtomicInteger(1)
        val startEntered = CountDownLatch(1)
        val allowSpawnToReturn = CountDownLatch(1)
        val startFinished = CountDownLatch(1)
        val stopStarted = CountDownLatch(1)
        val stopFinished = CountDownLatch(1)
        val registered = AtomicReference<FakeProcess?>()
        val stoppedChild = AtomicReference<FakeProcess?>()
        val startError = AtomicReference<Throwable?>()
        val stopError = AtomicReference<Throwable?>()

        Thread {
            try {
                gate.startIfCurrent(
                    isCurrent = { attempt.get() == 1 },
                    start = {
                        startEntered.countDown()
                        if (!allowSpawnToReturn.await(2, TimeUnit.SECONDS)) error("timed out waiting to finish fake spawn")
                        FakeProcess()
                    },
                    register = { registered.set(it) },
                )
            } catch (error: Throwable) {
                startError.set(error)
            } finally {
                startFinished.countDown()
            }
        }.start()

        try {
            assertTrue("spawn should enter its critical section", startEntered.await(2, TimeUnit.SECONDS))
            Thread {
                stopStarted.countDown()
                try {
                    val child = gate.withLock {
                        attempt.incrementAndGet()
                        registered.get()
                    }
                    stoppedChild.set(child)
                    child?.destroyForcibly()
                } catch (error: Throwable) {
                    stopError.set(error)
                } finally {
                    stopFinished.countDown()
                }
            }.start()

            assertTrue("stop thread should start", stopStarted.await(2, TimeUnit.SECONDS))
            assertFalse("stop must not pass an in-flight ProcessBuilder.start()", stopFinished.await(100, TimeUnit.MILLISECONDS))
        } finally {
            allowSpawnToReturn.countDown()
        }

        assertTrue("spawn should finish", startFinished.await(2, TimeUnit.SECONDS))
        assertTrue("stop should finish after the child is registered", stopFinished.await(2, TimeUnit.SECONDS))
        assertNull(startError.get())
        assertNull(stopError.get())
        assertNotNull("stop must see the child created by the in-flight spawn", stoppedChild.get())
        assertFalse("stop should reap the child before returning", stoppedChild.get()!!.isAlive)
    }

    @Test
    fun connectClaimCannotBeOvertakenByACancelledWarmStart() {
        val gate = ProcessLifecycleGate()
        val generation = AtomicInteger(1)
        val warmSpawnEntered = CountDownLatch(1)
        val allowWarmSpawnToReturn = CountDownLatch(1)
        val warmSpawnFinished = CountDownLatch(1)
        val claimStarted = CountDownLatch(1)
        val claimFinished = CountDownLatch(1)
        val registered = AtomicReference<FakeProcess?>()
        val claimedChild = AtomicReference<FakeProcess?>()
        val warmError = AtomicReference<Throwable?>()
        val claimError = AtomicReference<Throwable?>()
        val laterStarts = AtomicInteger()

        Thread {
            try {
                gate.startIfCurrent(
                    isCurrent = { generation.get() == 1 },
                    start = {
                        warmSpawnEntered.countDown()
                        if (!allowWarmSpawnToReturn.await(2, TimeUnit.SECONDS)) error("timed out waiting for warm spawn")
                        FakeProcess()
                    },
                    register = { registered.set(it) },
                )
            } catch (error: Throwable) {
                warmError.set(error)
            } finally {
                warmSpawnFinished.countDown()
            }
        }.start()

        try {
            assertTrue("warm start should pass its bind check and enter the lifecycle gate", warmSpawnEntered.await(2, TimeUnit.SECONDS))
            Thread {
                claimStarted.countDown()
                try {
                    claimedChild.set(gate.withLock {
                        generation.incrementAndGet()
                        registered.get()?.also { it.destroyForcibly() }
                    })
                } catch (error: Throwable) {
                    claimError.set(error)
                } finally {
                    claimFinished.countDown()
                }
            }.start()

            assertTrue("connect should start claiming the warm core", claimStarted.await(2, TimeUnit.SECONDS))
            assertFalse("connect must wait for a warm spawn already inside the gate", claimFinished.await(100, TimeUnit.MILLISECONDS))
        } finally {
            allowWarmSpawnToReturn.countDown()
        }

        assertTrue("warm spawn should finish", warmSpawnFinished.await(2, TimeUnit.SECONDS))
        assertTrue("connect claim should finish after capturing the child", claimFinished.await(2, TimeUnit.SECONDS))
        assertNull(warmError.get())
        assertNull(claimError.get())
        assertNotNull("connect must observe the core spawned before its claim", claimedChild.get())
        assertFalse("the claimed warm core must be stopped before the replacement start", claimedChild.get()!!.isAlive)

        val lateStart = gate.startIfCurrent(
            isCurrent = { generation.get() == 1 },
            start = { laterStarts.incrementAndGet(); FakeProcess() },
            register = {},
        )
        assertNull("the invalidated warm bind check must not start after connect claims the core", lateStart)
        assertEquals(0, laterStarts.get())
    }

    @Test
    fun invalidatedAttemptDoesNotStartAChild() {
        val gate = ProcessLifecycleGate()
        val attempt = AtomicInteger(1)
        val starts = AtomicInteger()
        gate.withLock { attempt.incrementAndGet() }

        val child = gate.startIfCurrent(
            isCurrent = { attempt.get() == 1 },
            start = { starts.incrementAndGet(); FakeProcess() },
            register = {},
        )

        assertNull(child)
        assertEquals(0, starts.get())
    }

    @Test
    fun cancelledConnectionOwnerBlocksSpawnEvenWhenRunnerGenerationIsUnchanged() {
        val gate = ProcessLifecycleGate()
        val runnerAttempt = AtomicInteger(1)
        val connectionOwnerActive = AtomicBoolean(true)
        val starts = AtomicInteger()
        connectionOwnerActive.set(false)

        val child = gate.startIfCurrent(
            isCurrent = { runnerAttempt.get() == 1 && connectionOwnerActive.get() },
            start = { starts.incrementAndGet(); FakeProcess() },
            register = {},
        )

        assertNull(child)
        assertEquals(0, starts.get())
    }

    private class FakeProcess : Process() {
        private val alive = AtomicBoolean(true)
        private val exited = CountDownLatch(1)

        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = ByteArrayInputStream(byteArrayOf())
        override fun getErrorStream(): InputStream = ByteArrayInputStream(byteArrayOf())
        override fun waitFor(): Int {
            exited.await()
            return 0
        }
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = exited.await(timeout, unit)
        override fun exitValue(): Int {
            if (alive.get()) throw IllegalThreadStateException("process is still alive")
            return 0
        }
        override fun destroy() {
            destroyForcibly()
        }
        override fun destroyForcibly(): Process {
            if (alive.compareAndSet(true, false)) exited.countDown()
            return this
        }
        override fun isAlive(): Boolean = alive.get()
    }
}
