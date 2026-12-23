package io.github.immaghzbad.aetherst.core

import android.net.VpnService
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalDnsResolverLifecycleTest {
    @Test
    fun shutdownClosesAnInFlightDnsSocketAndRejectsLaterQueries() {
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0))
        }
        val accepted = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        val serverThread = Thread {
            runCatching {
                server.accept().use { client ->
                    val greeting = ByteArray(3)
                    var offset = 0
                    while (offset < greeting.size) {
                        val count = client.getInputStream().read(greeting, offset, greeting.size - offset)
                        check(count > 0) { "test SOCKS listener closed before reading its greeting" }
                        offset += count
                    }
                    accepted.countDown()
                    releaseServer.await(5, TimeUnit.SECONDS)
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        val executor = Executors.newSingleThreadExecutor()
        val resolver = LocalDnsResolver(TestVpnService(), "127.0.0.1", server.localPort)
        val query = ByteArray(17).apply { this[5] = 1 }

        try {
            val resolving = executor.submit<ByteArray?> { resolver.resolve(query, "127.0.0.1") }
            assertTrue("resolver should connect to the test SOCKS listener", accepted.await(5, TimeUnit.SECONDS))

            resolver.shutdown()

            assertNull("shutdown must interrupt the blocked SOCKS handshake", resolving.get(2, TimeUnit.SECONDS))
            assertNull("DNS queries after shutdown are rejected", resolver.resolve(query, "127.0.0.1"))
        } finally {
            resolver.shutdown()
            releaseServer.countDown()
            runCatching { server.close() }
            executor.shutdownNow()
            serverThread.join(1_000)
        }
    }

    private class TestVpnService : VpnService()
}
