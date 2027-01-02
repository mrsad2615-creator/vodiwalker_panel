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

    @Test
    fun listenSocketsOnNeededPortsAreFoundByInodeAndOnlyThose() {
        val procNet = listOf(
            "  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode",
            // 127.0.0.1:1820 (0x071C) LISTEN, inode 4242
            "   0: 0100007F:071C 00000000:0000 0A 00000000:00000000 00:00000000 00000000 10123 0 4242 1",
            // 127.0.0.1:1920 (0x0780) ESTABLISHED, must be ignored
            "   1: 0100007F:0780 0100007F:C350 01 00000000:00000000 00:00000000 00000000 10123 0 5555 1",
            // 0.0.0.0:1819 (0x071B) LISTEN, inode 4343
            "   2: 00000000:071B 00000000:0000 0A 00000000:00000000 00:00000000 00000000 10123 0 4343 1",
            // 0.0.0.0:9999 LISTEN on an unrelated port, must be ignored
            "   3: 00000000:270F 00000000:0000 0A 00000000:00000000 00:00000000 00000000 10123 0 6666 1",
        )
        val found = CoreOrphans.parseListenInodes(procNet, setOf(1819, 1820, 1920))

        assertTrue(found == mapOf(4242L to 1820, 4343L to 1819))
    }
}
