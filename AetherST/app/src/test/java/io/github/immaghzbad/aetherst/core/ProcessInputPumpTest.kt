package io.github.immaghzbad.aetherst.core

import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProcessInputPumpTest {
    @Test
    fun nonInteractiveCoreDoesNotCreateAnInputPollingJob() = runTest {
        val output = ByteArrayOutputStream()
        val providerCalls = AtomicInteger()

        val job = ProcessInputPump.start(
            scope = this,
            inputProvider = null,
            outputStream = { providerCalls.incrementAndGet(); output },
            onSent = {},
            onFailure = {},
        )

        assertNull("pre-warm and probe cores have no interactive input to pump", job)
        assertEquals("a disabled pump must not touch process stdin", 0, providerCalls.get())
    }

    @Test
    fun blankInputDoesNotBusyPollTheProvider() = runTest {
        val providerCalls = AtomicInteger()
        val job = checkNotNull(
            ProcessInputPump.start(
                scope = this,
                inputProvider = { providerCalls.incrementAndGet(); "" },
                outputStream = { ByteArrayOutputStream() },
                onSent = {},
                onFailure = {},
            ),
        )

        runCurrent()
        assertEquals(1, providerCalls.get())
        advanceTimeBy(999L)
        runCurrent()

        assertTrue("empty input must be polled no more than once per 100 ms", providerCalls.get() <= 10)
        job.cancelAndJoin()
    }

    @Test
    fun interactiveInputIsWrittenAndFlushed() = runTest {
        val output = ByteArrayOutputStream()
        var calls = 0
        val job = checkNotNull(
            ProcessInputPump.start(
                scope = this,
                inputProvider = {
                    calls++
                    if (calls == 1) "123456" else kotlinx.coroutines.awaitCancellation()
                },
                outputStream = { output },
                onSent = {},
                onFailure = {},
            ),
        )

        runCurrent()

        assertEquals("123456${System.lineSeparator()}", output.toString())
        job.cancelAndJoin()
    }
}
