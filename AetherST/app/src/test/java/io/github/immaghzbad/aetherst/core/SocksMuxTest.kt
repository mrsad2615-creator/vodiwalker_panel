package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SocksMuxTest {
    @Test
    fun requiredChainRejectsNonIranianConnectInsteadOfFallingBackToDirectCore() {
        val directCore = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val directConnectionObserved = CountDownLatch(1)
        val directCoreThread = Thread {
            try {
                directCore.accept().use { socket ->
                    directConnectionObserved.countDown()
                    val input = DataInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()
                    input.readUnsignedByte() // SOCKS version
                    val methodCount = input.readUnsignedByte()
                    input.readFully(ByteArray(methodCount))
                    output.write(byteArrayOf(0x05, 0x00))
                    output.flush()

                    val requestHead = ByteArray(4)
                    input.readFully(requestHead)
                    when (requestHead[3].toInt() and 0xFF) {
                        0x01 -> input.readFully(ByteArray(4))
                        0x03 -> input.readFully(ByteArray(input.readUnsignedByte()))
                        0x04 -> input.readFully(ByteArray(16))
                    }
                    input.readFully(ByteArray(2))
                    output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                    output.flush()
                    while (input.read() >= 0) Unit
                }
            } catch (_: IOException) {
                // The test closes the listener and client during teardown.
            }
        }.apply {
            isDaemon = true
            name = "socks-mux-test-direct-core"
            start()
        }

        val muxPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val mux = SocksMux("127.0.0.1", muxPort)
        mux.setChainRequired(true)

        try {
            mux.start(directCore.localPort)
            Socket().use { client ->
                client.soTimeout = 2_000
                client.connect(InetSocketAddress("127.0.0.1", muxPort), 2_000)
                val input = DataInputStream(client.getInputStream())
                val output = client.getOutputStream()

                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                assertEquals(0x05, input.readUnsignedByte())
                assertEquals(0x00, input.readUnsignedByte())

                val host = "example.com".toByteArray(Charsets.US_ASCII)
                output.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, host.size.toByte()))
                output.write(host)
                output.write(byteArrayOf(0x01, 0xBB.toByte())) // port 443
                output.flush()

                assertEquals(0x05, input.readUnsignedByte())
                assertEquals(0x03, input.readUnsignedByte()) // REP_UNREACHABLE / fail closed
            }

            assertFalse(
                "A required-but-unavailable Psiphon chain must not open a socket to the direct core",
                directConnectionObserved.await(250, TimeUnit.MILLISECONDS),
            )
        } finally {
            mux.stop()
            runCatching { directCore.close() }
            runCatching { directCoreThread.join(500) }
        }
    }
}
