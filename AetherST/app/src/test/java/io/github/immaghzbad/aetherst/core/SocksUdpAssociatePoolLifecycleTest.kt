package io.github.immaghzbad.aetherst.core

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocksUdpAssociatePoolLifecycleTest {
    @Test
    fun resetClosesAnInFlightHandshakeWithoutWaitingForTheHandshakeLock() {
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        }
        val accepted = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        val acceptedSocket = java.util.concurrent.atomic.AtomicReference<Socket?>()
        val serverThread = Thread {
            runCatching {
                server.accept().use { peer ->
                    acceptedSocket.set(peer)
                    val greeting = ByteArray(3)
                    var offset = 0
                    while (offset < greeting.size) {
                        val count = peer.getInputStream().read(greeting, offset, greeting.size - offset)
                        check(count > 0) { "pool closed before sending the SOCKS greeting" }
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
        val running = AtomicBoolean(true)
        val establishExecutor = Executors.newSingleThreadExecutor()
        val resetExecutor = Executors.newSingleThreadExecutor()
        val pool = SocksUdpAssociatePool(
            currentUpstream = { "127.0.0.1" to server.localPort },
            isRunning = { running.get() },
            connectTimeoutMs = { 10_000 },
            establish = { socket, host, port ->
                socket.connect(InetSocketAddress(host, port), 1_000)
                socket.soTimeout = 10_000
                socket.getOutputStream().write(byteArrayOf(5, 1, 0))
                socket.getOutputStream().flush()
                val response = ByteArray(2)
                var offset = 0
                while (offset < response.size) {
                    val count = socket.getInputStream().read(response, offset, response.size - offset)
                    check(count > 0) { "the test peer closed before replying" }
                    offset += count
                }
                SocksUdpAssociatePool.AssociationAttempt(null, multiplexUnsupported = true)
            },
        )

        val establishing = establishExecutor.submit<InetSocketAddress?> { pool.relayFor() }
        try {
            assertTrue("the upstream should accept the test handshake", accepted.await(3, TimeUnit.SECONDS))

            val reset = resetExecutor.submit { pool.reset() }
            reset.get(2, TimeUnit.SECONDS)
            assertNull("reset must close the blocked control socket", establishing.get(2, TimeUnit.SECONDS))
        } finally {
            running.set(false)
            releaseServer.countDown()
            runCatching { acceptedSocket.get()?.close() }
            runCatching { server.close() }
            pool.reset()
            establishExecutor.shutdownNow()
            resetExecutor.shutdownNow()
            serverThread.join(1_000)
        }
    }

}
