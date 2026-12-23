package io.github.immaghzbad.aetherst.core

import android.net.VpnService
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SocksTunBridgeLifecycleTest {
    @Test
    fun stopAndAwaitDrainsThePollerAndIsIdempotent() = runBlocking {
        val tunPair = ParcelFileDescriptor.createSocketPair()
        val bridge = SocksTunBridge(
            vpnService = TestVpnService(),
            tunDescriptor = tunPair[0],
            blockedPackagesProvider = { emptySet() },
            routingEngine = RoutingEngine(emptyList()),
        )

        try {
            bridge.start()

            assertTrue("TUN workers should stop inside their bounded drain window", bridge.stopAndAwait())
            assertTrue("repeated stop remains a completed shutdown", bridge.stopAndAwait())
        } finally {
            bridge.stop()
            tunPair.forEach { runCatching { it.close() } }
        }
    }

    private class TestVpnService : VpnService()
}
