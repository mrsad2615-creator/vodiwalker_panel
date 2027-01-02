package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloakStartupReadinessTest {
    @Test
    fun waitsForNativeListenerReadiness() {
        var nowNanos = 0L
        var reads = 0

        val ready = CloakStartupReadiness.awaitReady(
            timeoutMs = 100L,
            isCurrent = { true },
            startupStatus = {
                reads++
                if (reads < 3) CloakStartupReadiness.PENDING else CloakStartupReadiness.READY
            },
            nowNanos = { nowNanos },
            sleepMillis = { nowNanos += it * 1_000_000L },
        )

        assertTrue(ready)
        assertTrue("the native state must be polled until the listener is ready", reads >= 3)
    }

    @Test
    fun rejectsAnExplicitNativeStartupFailureImmediately() {
        var nowNanos = 0L

        val ready = CloakStartupReadiness.awaitReady(
            timeoutMs = 5_000L,
            isCurrent = { true },
            startupStatus = { CloakStartupReadiness.FAILED },
            nowNanos = { nowNanos },
            sleepMillis = { nowNanos += it * 1_000_000L },
        )

        assertFalse(ready)
        assertTrue("known failure should not spend the startup timeout", nowNanos == 0L)
    }

    @Test
    fun rejectsAListenerThatNeverBecomesReadyBeforeDeadline() {
        var nowNanos = 0L

        val ready = CloakStartupReadiness.awaitReady(
            timeoutMs = 40L,
            isCurrent = { true },
            startupStatus = { CloakStartupReadiness.PENDING },
            nowNanos = { nowNanos },
            sleepMillis = { nowNanos += it * 1_000_000L },
        )

        assertFalse(ready)
        assertTrue("wait must remain bounded by the supplied deadline", nowNanos <= 40_000_000L)
    }

    @Test
    fun rejectsReadinessAfterTheLifecycleAttemptWasCancelled() {
        var current = true
        val ready = CloakStartupReadiness.awaitReady(
            timeoutMs = 100L,
            isCurrent = { current },
            startupStatus = { CloakStartupReadiness.PENDING },
            nowNanos = { 0L },
            sleepMillis = { current = false },
        )

        assertFalse(ready)
    }
}
