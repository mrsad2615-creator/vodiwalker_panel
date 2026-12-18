package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreOrphansTest {
    @Test
    fun onlyTheExactAppOwnedCoreExecutableIsEligibleForReaping() {
        val bundled = "/data/app/~~aether/base.apk!/lib/arm64/libaether.so"
        val copied = "/data/user/0/io.github.immaghzbad.aetherst/files/bin/aether_core"
        val owned = setOf(bundled, copied)

        assertTrue(CoreOrphans.isOwnedCoreExecutable(bundled, owned))
        assertTrue(CoreOrphans.isOwnedCoreExecutable("$copied (deleted)", owned))
        assertFalse(CoreOrphans.isOwnedCoreExecutable("/data/app/other.package/lib/arm64/libaether.so", owned))
        assertFalse(CoreOrphans.isOwnedCoreExecutable("/tmp/aether_core", owned))
    }
}
