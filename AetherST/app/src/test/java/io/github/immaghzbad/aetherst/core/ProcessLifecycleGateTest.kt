package io.github.immaghzbad.aetherst.core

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
