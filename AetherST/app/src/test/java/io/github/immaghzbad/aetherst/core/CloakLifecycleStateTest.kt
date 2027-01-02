package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloakLifecycleStateTest {
    @Test
    fun lateNativeStartCompletionCannotRestoreRunningAfterStop() {
        val lifecycle = CloakLifecycleState()
        val start = lifecycle.beginStart()

        assertTrue(lifecycle.isStarting(start))
        val stop = lifecycle.beginStop()
        assertTrue("a pending native start may still own resources", stop.mayOwnNativeResources)
        assertTrue(lifecycle.isStopped(stop.token))
        assertFalse(lifecycle.completeStart(start, started = true))
        assertNull(lifecycle.currentRunningToken())
    }

    @Test
    fun staleStartCannotOverwriteANewerStartGeneration() {
        val lifecycle = CloakLifecycleState()
        val oldStart = lifecycle.beginStart()
        val stop = lifecycle.beginStop()
        val newStart = lifecycle.beginStart()
        assertEquals("stop records only the generation it invalidated", oldStart, stop.invalidatedToken)
        assertFalse("a newer start supersedes the older stop request", lifecycle.isStopped(stop.token))
        assertFalse("an older stop must not target the newer tail generation", stop.invalidatedToken == newStart)

        assertFalse(lifecycle.completeStart(oldStart, started = true))
        assertTrue(lifecycle.isStarting(newStart))
        assertTrue(lifecycle.completeStart(newStart, started = true))
        assertNotNull(lifecycle.currentRunningToken())
    }

    @Test
    fun staleNativeExitCannotStopANewerRunningGeneration() {
        val lifecycle = CloakLifecycleState()
        val oldStart = lifecycle.beginStart()
        assertTrue(lifecycle.completeStart(oldStart, started = true))

        val newStart = lifecycle.beginStart()
        assertTrue(lifecycle.completeStart(newStart, started = true))
        assertFalse(lifecycle.markNativeStopped(oldStart))
        assertTrue(lifecycle.isRunning(newStart))
    }

    @Test
    fun nativeExitMarksOnlyItsCurrentRunningGenerationStopped() {
        val lifecycle = CloakLifecycleState()
        val start = lifecycle.beginStart()
        assertTrue(lifecycle.completeStart(start, started = true))

        assertTrue(lifecycle.markNativeStopped(start))
        assertNull(lifecycle.currentRunningToken())
        assertFalse(lifecycle.markNativeStopped(start))
        assertFalse(lifecycle.beginStop().mayOwnNativeResources)
    }
}
