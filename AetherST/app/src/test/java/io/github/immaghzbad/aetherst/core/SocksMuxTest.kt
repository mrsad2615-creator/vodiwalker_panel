package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.model.RoutingRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun closeFlowsOnRetiredUpstreamResetsOldConnectionsButKeepsNewRouteUsable() {
        val oldCore = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val newCore = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val muxPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val mux = SocksMux("127.0.0.1", muxPort)
        var oldClient: Socket? = null
        var newClient: Socket? = null
        var oldCoreFlow: Socket? = null
        var newCoreFlow: Socket? = null

        try {
            mux.start(oldCore.localPort)
            oldClient = Socket().apply {
                soTimeout = 2_000
                connect(InetSocketAddress("127.0.0.1", muxPort), 2_000)
            }
            oldCoreFlow = oldCore.accept().apply { soTimeout = 2_000 }
            val oldFlowDeadline = System.currentTimeMillis() + 2_000
            while (mux.flowsOn(oldCore.localPort) == 0 && System.currentTimeMillis() < oldFlowDeadline) Thread.yield()
            assertEquals(1, mux.flowsOn(oldCore.localPort))

            mux.setUpstream(newCore.localPort)
            newClient = Socket().apply {
                soTimeout = 2_000
                connect(InetSocketAddress("127.0.0.1", muxPort), 2_000)
            }
            newCoreFlow = newCore.accept().apply { soTimeout = 2_000 }
            val newFlowDeadline = System.currentTimeMillis() + 2_000
            while (mux.flowsOn(newCore.localPort) == 0 && System.currentTimeMillis() < newFlowDeadline) Thread.yield()
            assertEquals(1, mux.flowsOn(newCore.localPort))

            val oldClientSocket = checkNotNull(oldClient)
            val newClientSocket = checkNotNull(newClient)
            val oldCoreSocket = checkNotNull(oldCoreFlow)
            val newCoreSocket = checkNotNull(newCoreFlow)
            assertEquals(1, mux.closeFlowsOn(oldCore.localPort))
            assertEquals(-1, oldClientSocket.getInputStream().read())
            assertEquals(-1, oldCoreSocket.getInputStream().read())

            newClientSocket.getOutputStream().write(0x42)
            newClientSocket.getOutputStream().flush()
            assertEquals(0x42, newCoreSocket.getInputStream().read())
            assertEquals(0, mux.flowsOn(oldCore.localPort))
        } finally {
            mux.stop()
            runCatching { oldClient?.close() }
            runCatching { newClient?.close() }
            runCatching { oldCoreFlow?.close() }
            runCatching { newCoreFlow?.close() }
            runCatching { oldCore.close() }
            runCatching { newCore.close() }
        }
    }

    @Test
    fun directRuleDestinationUsesCoreBeforeAnExplicitlySelectedChain() {
        val directCore = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val chain = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val coreConnectionObserved = CountDownLatch(1)
        val chainConnectionObserved = CountDownLatch(1)
        val coreThread = Thread {
            try {
                directCore.accept().use { socket ->
                    coreConnectionObserved.countDown()
                    val input = DataInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()
                    input.readUnsignedByte()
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
            name = "socks-mux-test-direct-policy-core"
            start()
        }
        val chainThread = Thread {
            try {
                chain.accept().use { chainConnectionObserved.countDown() }
            } catch (_: IOException) {
                // The test closes the unused listener during teardown.
            }
        }.apply {
            isDaemon = true
            name = "socks-mux-test-direct-policy-chain"
            start()
        }

        val muxPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val directClassifier = requireNotNull(
            IranSplit.classifier(
                AetherConfig(
                    iranBypass = false,
                    routingRules = listOf(RoutingRule("full:manual-direct.example.net", RoutingMode.DIRECT)),
                ),
            ) { null },
        )
        val mux = SocksMux("127.0.0.1", muxPort).apply {
            setChainRequired(true)
            setCoreRouteClassifier(directClassifier)
        }

        try {
            mux.start(directCore.localPort)
            mux.setChainUpstream(chain.localPort)
            Socket().use { client ->
                client.soTimeout = 2_000
                client.connect(InetSocketAddress("127.0.0.1", muxPort), 2_000)
                val input = DataInputStream(client.getInputStream())
                val output = client.getOutputStream()

                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                assertEquals(0x05, input.readUnsignedByte())
                assertEquals(0x00, input.readUnsignedByte())

                val host = "manual-direct.example.net".toByteArray(Charsets.US_ASCII)
                output.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, host.size.toByte()))
                output.write(host)
                output.write(byteArrayOf(0x01, 0xBB.toByte())) // port 443
                output.flush()

                assertEquals(0x05, input.readUnsignedByte())
                assertEquals("A DIRECT rule is sent to the core for enforcement", 0x00, input.readUnsignedByte())
            }

            assertTrue(coreConnectionObserved.await(2, TimeUnit.SECONDS))
            assertFalse(
                "A matching DIRECT rule must not take the selected Psiphon chain as its first road",
                chainConnectionObserved.await(250, TimeUnit.MILLISECONDS),
            )
        } finally {
            mux.stop()
            runCatching { directCore.close() }
            runCatching { chain.close() }
            runCatching { coreThread.join(500) }
            runCatching { chainThread.join(500) }
        }
    }

    @Test
    fun occupiedConfiguredMuxPortCanMoveToAnOsAssignedPortAndRebindAfterStop() {
        val occupied = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val directCore = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val directConnectionObserved = CountDownLatch(1)
        val directCoreThread = Thread {
            try {
                directCore.accept().use { directConnectionObserved.countDown() }
            } catch (_: IOException) {
                // The test closes the listener during teardown.
            }
        }.apply {
            isDaemon = true
            name = "socks-mux-test-os-assigned-required-chain-core"
            start()
        }
        val occupiedPort = occupied.localPort
        val configured = SocksMux("127.0.0.1", occupiedPort).apply { setChainRequired(true) }
        val fallback = SocksMux("127.0.0.1", 0).apply { setChainRequired(true) }

        try {
            try {
                configured.start(1_820)
                throw AssertionError("configured mux bind should fail while another listener owns the port")
            } catch (_: java.net.BindException) {
                // The controller may only fall back to another local mux port, never to a direct core route.
            }
            assertFalse(configured.isActive)
            assertFalse(configured.chainActive())

            fallback.start(directCore.localPort)
            val actualPort = fallback.listenPort
            assertTrue(actualPort in 1..65_535)
            assertTrue(actualPort != occupiedPort)
            assertFalse("the mux should own the OS-assigned endpoint", LocalPortAvailability.canBind("127.0.0.1", actualPort))
            assertTrue(fallback.isActive)
            Socket().use { client ->
                client.soTimeout = 2_000
                client.connect(InetSocketAddress("127.0.0.1", actualPort), 2_000)
                val input = DataInputStream(client.getInputStream())
                val output = client.getOutputStream()
                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                assertEquals(0x05, input.readUnsignedByte())
                assertEquals(0x00, input.readUnsignedByte())
                val host = "example.com".toByteArray(Charsets.US_ASCII)
                output.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, host.size.toByte()))
                output.write(host)
                output.write(byteArrayOf(0x01, 0xBB.toByte()))
                output.flush()
                assertEquals(0x05, input.readUnsignedByte())
                assertEquals(0x03, input.readUnsignedByte())
            }
            assertFalse(
                "rebinding a required chain must not route to the direct core while the chain is absent",
                directConnectionObserved.await(250, TimeUnit.MILLISECONDS),
            )

            fallback.stop()
            assertFalse(fallback.isActive)
            val muxPortCanBeRebound = runCatching {
                ServerSocket().use { probe ->
                    // Match SocksMux's SO_REUSEADDR setting so a recent TCP TIME_WAIT does not
                    // look like a still-open listener after stop() has released the port.
                    probe.reuseAddress = true
                    probe.bind(InetSocketAddress("127.0.0.1", actualPort), 1)
                }
            }.isSuccess
            assertTrue("stop must release the alternate mux socket for rebind", muxPortCanBeRebound)

            fallback.start(1_820)
            assertTrue("the same mux object must support a clean reconnect", fallback.isActive)
        } finally {
            fallback.stop()
            configured.stop()
            occupied.close()
            runCatching { directCore.close() }
            runCatching { directCoreThread.join(500) }
        }

        assertTrue("the originally configured port becomes available after its owner closes", LocalPortAvailability.canBind("127.0.0.1", occupiedPort))
    }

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
