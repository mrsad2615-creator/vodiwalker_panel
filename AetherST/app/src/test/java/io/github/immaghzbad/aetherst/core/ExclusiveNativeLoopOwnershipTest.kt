package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExclusiveNativeLoopOwnershipTest {
    @Test
    fun onlyOneNativeLoopCanOwnTheProcessWideStartStopApi() {
        val ownership = ExclusiveNativeLoopOwnership()
        val first = ownership.tryAcquire()

        assertNotNull(first)
        assertNull(ownership.tryAcquire())
        assertFalse(ownership.release(first!! + 1))
        assertTrue(ownership.isOwnedBy(first))
        assertTrue(ownership.release(first))

        val second = ownership.tryAcquire()
        assertNotNull(second)
        assertNotEquals(first, second)
        assertFalse("a late cleanup must not release a newer loop", ownership.release(first))
        assertTrue(ownership.isOwnedBy(second!!))
        assertTrue(ownership.release(second))
        assertFalse(ownership.isOwnedBy(second))
    }
}
