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
class SocksTunBridgeOwnerLifecycleTest {
    @Test
    fun replacementServiceDrainsThePreviousBridgeBeforeStartingItsOwn() = runBlocking {
        val firstPipe = ParcelFileDescriptor.createPipe()
        val secondPipe = ParcelFileDescriptor.createPipe()
        val firstToken = SocksTunBridgeOwnerToken(serviceInstanceId = 41, commandId = 10, attemptId = 1, ownerGeneration = 100)
        val secondToken = SocksTunBridgeOwnerToken(serviceInstanceId = 42, commandId = 11, attemptId = 2, ownerGeneration = 101)
        val first = newBridge(firstPipe[0])
        val second = newBridge(secondPipe[0])

        try {
            assertTrue(SocksTunBridgeOwner.start(first, firstToken) { true })
            assertTrue(SocksTunBridgeOwner.stopBeforeNewAttempt(first, firstToken, secondToken))
            assertTrue(SocksTunBridgeOwner.start(second, secondToken) { true })
            assertTrue("the previous service bridge should already be fully drained", first.stopAndAwait())
            assertTrue(SocksTunBridgeOwner.stop(second, secondToken))
        } finally {
            runCatching { SocksTunBridgeOwner.stop(first, firstToken) }
            runCatching { SocksTunBridgeOwner.stop(second, secondToken) }
            firstPipe.forEach { runCatching { it.close() } }
            secondPipe.forEach { runCatching { it.close() } }
        }
    }

    private fun newBridge(descriptor: ParcelFileDescriptor) = SocksTunBridge(
        vpnService = TestVpnService(),
        tunDescriptor = descriptor,
        blockedPackagesProvider = { emptySet() },
        routingEngine = RoutingEngine(emptyList()),
    )

    private class TestVpnService : VpnService()
}
