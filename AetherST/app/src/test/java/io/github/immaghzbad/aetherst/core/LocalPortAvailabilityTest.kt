package io.github.immaghzbad.aetherst.core

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

class LocalPortAvailabilityTest {
    @Test
    fun detectsAnOccupiedLoopbackListenerByAttemptingToBind() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            assertFalse(LocalPortAvailability.canBind("127.0.0.1", server.localPort))
        }
    }

    @Test
    fun aPortOnlyInTimeWaitIsAvailableToTheNextCore() {
        // The listener side closes first, leaving TIME_WAIT on its port with no listener behind it. The cores bind
        // with SO_REUSEADDR, so the preflight must not report that port as occupied (device log: 1820/1920).
        val listener = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port = listener.localPort
        val client = java.net.Socket("127.0.0.1", port)
        val accepted = listener.accept()
        accepted.getOutputStream().write(1)
        accepted.getOutputStream().flush()
        client.getInputStream().read()
        accepted.close()
        client.getInputStream().read()
        client.close()
        listener.close()
        Thread.sleep(200)

        assertTrue(LocalPortAvailability.canBind("127.0.0.1", port))
    }

    @Test
    fun aLiveListenerStillBlocksThePortEvenWithReuseEnabled() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            assertFalse(LocalPortAvailability.canBind("127.0.0.1", server.localPort))
        }
    }

    @Test
    fun detectsAnAvailablePortAfterThePreviousListenerCloses() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        server.close()

        assertTrue(LocalPortAvailability.canBind("127.0.0.1", port))
    }

    @Test
    fun sessionCorePreflightIncludesItsHttpListenerOnlyWhenEnabled() {
        assertEquals(
            listOf(1_820, 1_920),
            LocalPortAvailability.requiredCoreListenerPorts(1_820, httpProxyEnabled = true, httpProxyPort = 1_920),
        )
        assertEquals(
            listOf(1_820),
            LocalPortAvailability.requiredCoreListenerPorts(1_820, httpProxyEnabled = false, httpProxyPort = 1_920),
        )
    }

    @Test
    fun excludesAProbePortWhenItsHttpCompanionIsOccupied() = runBlocking {
        var httpServer: ServerSocket? = null
        var socksPort = 0
        var attempts = 0
        while (httpServer == null && attempts < 16) {
            attempts++
            val candidateServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
            val candidatePort = candidateServer.localPort - ConnectionScout.PROBE_HTTP_PORT_OFFSET
            if (candidatePort in 1..65_535 && LocalPortAvailability.canBind("127.0.0.1", candidatePort)) {
                httpServer = candidateServer
                socksPort = candidatePort
            } else {
                candidateServer.close()
            }
        }
        val occupiedHttpServer = checkNotNull(httpServer) { "could not find a free SOCKS/occupied HTTP port pair" }
        try {
            assertTrue(LocalPortAvailability.canBind("127.0.0.1", socksPort))
            assertFalse(LocalPortAvailability.canBind("127.0.0.1", occupiedHttpServer.localPort))
            val availablePairs = LocalPortAvailability.bindablePortPairs(
                "127.0.0.1",
                listOf(socksPort),
                ConnectionScout.PROBE_HTTP_PORT_OFFSET,
            )
            assertFalse(socksPort in availablePairs)
        } finally {
            occupiedHttpServer.close()
        }
    }

    @Test
    fun waitsForARecentlyReleasedCorePortBeforeStartingAnotherCore() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val waiting = async {
            LocalPortAvailability.awaitBindable("127.0.0.1", listOf(port), timeoutMs = 1_000L, pollMs = 20L)
        }

        delay(80L)
        server.close()

        assertTrue(waiting.await())
    }

    @Test
    fun waitsForBothCoreListenersBeforeAReplacementCanStart() = runBlocking {
        val socks = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val http = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val waiting = async {
            LocalPortAvailability.awaitBindable(
                "127.0.0.1",
                listOf(socks.localPort, http.localPort),
                timeoutMs = 1_000L,
                pollMs = 10L,
            )
        }

        try {
            delay(80L)
            socks.close()
            delay(80L)
            assertFalse("the HTTP listener must keep the restart gate closed", waiting.isCompleted)
            http.close()
            assertTrue("replacement starts only after both sockets can bind", waiting.await())
        } finally {
            socks.close()
            http.close()
        }
    }
}
