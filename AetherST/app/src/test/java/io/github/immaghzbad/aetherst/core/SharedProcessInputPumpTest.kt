package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.core.SharedProcessInputPump
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SharedProcessInputPumpTest {
    @Test
    fun absentProviderDoesNotCreateAnInputJob() = runTest {
        var writes = 0
        val job = SharedProcessInputPump.start(
            scope = this,
            inputProvider = null,
            writeInput = { writes++ },
        )

        assertNull(job)
        assertEquals(0, writes)
    }

    @Test
    fun repeatedEmptyInputIsBackedOff() = runTest {
        val providerCalls = AtomicInteger()
        val job = checkNotNull(
            SharedProcessInputPump.start(
                scope = this,
                inputProvider = { providerCalls.incrementAndGet(); "" },
                writeInput = {},
            ),
        )

        runCurrent()
        assertEquals(1, providerCalls.get())
        advanceTimeBy(999L)
        runCurrent()

        assertTrue("empty input must not be polled more than once per 100 ms", providerCalls.get() <= 10)
        job.cancelAndJoin()
    }

    @Test
    fun interactiveInputIsWrittenAndReportedOnce() = runTest {
        var calls = 0
        val written = mutableListOf<String>()
        val sent = mutableListOf<String>()
        val job = checkNotNull(
            SharedProcessInputPump.start(
                scope = this,
                inputProvider = {
                    calls++
                    if (calls == 1) "123456" else awaitCancellation()
                },
                writeInput = { written += it },
                onSent = { sent += it },
            ),
        )

        runCurrent()

        assertEquals(listOf("123456"), written)
        assertEquals(listOf("123456"), sent)
        job.cancelAndJoin()
    }

    @Test
    fun writerFailureIsReportedWithoutEscapingTheRunnerScope() = runTest {
        var failure: Exception? = null
        val job = checkNotNull(
            SharedProcessInputPump.start(
                scope = this,
                inputProvider = { "123456" },
                writeInput = { throw IOException("pipe closed") },
                onFailure = { failure = it },
            ),
        )

        runCurrent()

        assertEquals("pipe closed", failure?.message)
        assertTrue(job.isCompleted)
    }
}
