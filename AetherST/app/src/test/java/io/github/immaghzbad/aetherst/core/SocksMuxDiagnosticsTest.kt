package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SocksMuxDiagnosticsTest {
    @Test
    fun udpAssociationSummaryReportsTheRoadThatAcceptedEachAssociation() {
        FakeSocksUpstream().use { core ->
            FakeSocksUpstream().use { chain ->
                val mux = newMux(core.port)
                try {
                    mux.setChainUpstream(chain.port)
                    mux.setChainDirectAlive(true)

                    assertEquals(0, udpAssociate(mux.listenPort))
                    assertEquals(3, core.awaitCommand())
                    assertNull(chain.awaitCommand(150))
                    assertTrue(awaitSummary(mux, "udp associations core=1 chain=0").contains("udp associations"))

                    mux.setChainDirectAlive(false)
                    assertEquals(0, udpAssociate(mux.listenPort))
                    assertEquals(3, chain.awaitCommand())
                    assertNull(core.awaitCommand(150))
                    assertTrue(awaitSummary(mux, "udp associations core=1 chain=1").contains("udp associations"))
                } finally {
                    mux.stop()
                }
            }
        }
    }

    @Test
    fun udpAssociationFallbackIsCountedOnTheRoadThatSucceeded() {
        FakeSocksUpstream(replyCodes = listOf(0x05)).use { refusingCore ->
            FakeSocksUpstream().use { chain ->
                val mux = newMux(refusingCore.port)
                try {
                    mux.setChainUpstream(chain.port)
                    mux.setChainDirectAlive(true)

                    assertEquals(0, udpAssociate(mux.listenPort))
                    assertEquals(3, refusingCore.awaitCommand())
                    assertEquals(3, chain.awaitCommand())
                    val summary = awaitSummary(mux, "udp associations core=0 chain=1")
                    assertFalse("Failed core attempts are not established UDP associations", summary.contains("core=1"))
                } finally {
                    mux.stop()
                }
            }
        }
    }

    @Test
    fun requiredButUnavailableChainFailsClosedForUdpAssociation() {
        FakeSocksUpstream().use { core ->
            val mux = newMux(core.port).apply { setChainRequired(true) }
            try {
                assertEquals(0x03, udpAssociate(mux.listenPort)) // REP_UNREACHABLE
                assertNull("A required chain must not leak UDP association to the core", core.awaitCommand(250))
                assertEquals("No successful association should be counted", "", mux.summary())
            } finally {
                mux.stop()
            }
        }
    }

    private fun newMux(corePort: Int): SocksMux {
        val listenPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        return SocksMux("127.0.0.1", listenPort).also { it.start(corePort) }
    }

    private fun udpAssociate(muxPort: Int): Int = Socket().use { client ->
        client.soTimeout = 2_000
        client.connect(InetSocketAddress("127.0.0.1", muxPort), 2_000)
        val input = DataInputStream(client.getInputStream())
        val output = client.getOutputStream()

        output.write(byteArrayOf(0x05, 0x01, 0x00))
        output.flush()
        assertEquals(0x05, input.readUnsignedByte())
        assertEquals(0x00, input.readUnsignedByte())

        // SOCKS5 UDP ASSOCIATE with an unspecified client relay address.
        output.write(byteArrayOf(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        output.flush()
        val reply = ByteArray(4)
        input.readFully(reply)
        when (reply[3].toInt() and 0xFF) {
            0x01 -> input.readFully(ByteArray(4))
            0x03 -> input.readFully(ByteArray(input.readUnsignedByte()))
            0x04 -> input.readFully(ByteArray(16))
            else -> error("Unexpected SOCKS reply address type ${reply[3].toInt() and 0xFF}")
        }
        input.readFully(ByteArray(2))
        reply[1].toInt() and 0xFF
    }

    private fun awaitSummary(mux: SocksMux, expected: String): String {
        val deadline = System.currentTimeMillis() + 2_000
        var current = mux.summary()
        while (expected !in current && System.currentTimeMillis() < deadline) {
            Thread.sleep(5)
            current = mux.summary()
        }
        assertTrue("Expected '$expected' in mux summary, got '$current'", expected in current)
        return current
    }

    private class FakeSocksUpstream(private val replyCodes: List<Int> = listOf(0x00)) : AutoCloseable {
        private val listener = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port: Int = listener.localPort
        private val commands = LinkedBlockingQueue<Int>()
        private val replyIndex = AtomicInteger(0)
        private val acceptThread = Thread({
            while (!listener.isClosed) {
                val client = try {
                    listener.accept()
                } catch (_: IOException) {
                    break
                }
                Thread({ respond(client) }, "socks-mux-diagnostic-upstream").apply {
                    isDaemon = true
                    start()
                }
            }
        }, "socks-mux-diagnostic-accept").apply {
            isDaemon = true
            start()
        }

        fun awaitCommand(timeoutMs: Long = 2_000): Int? = commands.poll(timeoutMs, TimeUnit.MILLISECONDS)

        private fun respond(client: Socket) {
            try {
                client.use { socket ->
                    socket.soTimeout = 2_000
                    val input = DataInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()
                    if (input.readUnsignedByte() != 0x05) throw IOException("not SOCKS5")
                    val methodCount = input.readUnsignedByte()
                    input.readFully(ByteArray(methodCount))
                    output.write(byteArrayOf(0x05, 0x00))
                    output.flush()

                    val request = ByteArray(4)
                    input.readFully(request)
                    val command = request[1].toInt() and 0xFF
                    when (request[3].toInt() and 0xFF) {
                        0x01 -> input.readFully(ByteArray(4))
                        0x03 -> input.readFully(ByteArray(input.readUnsignedByte()))
                        0x04 -> input.readFully(ByteArray(16))
                        else -> throw IOException("bad SOCKS address type")
                    }
                    input.readFully(ByteArray(2))
                    commands.offer(command)

                    val index = replyIndex.getAndIncrement()
                    val code = replyCodes.getOrElse(index) { replyCodes.lastOrNull() ?: 0x00 }
                    output.write(byteArrayOf(0x05, code.toByte(), 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    output.flush()
                    while (input.read() >= 0) Unit
                }
            } catch (_: IOException) {
                // The mux closes rejected upstreams and clients during normal test teardown.
            }
        }

        override fun close() {
            runCatching { listener.close() }
            runCatching { acceptThread.join(500) }
        }
    }
}
