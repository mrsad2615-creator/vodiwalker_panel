package io.github.immaghzbad.aetherst.shared.data

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PingRepositoryTest {
    @Test
    fun httpLatencyIsLabeledWhenNoTcpConnectMeasurementExists() {
        val state = PingState(tcpConnectMs = -1, httpResponseMs = 123)

        assertEquals("HTTP", state.displayMetric)
        assertEquals(123L, state.displayLatencyMs)
    }

    @Test
    fun reportsTcpConnectAndHttpResponseTimesAsSeparateMeasurements() = runBlocking {
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val responseCount = AtomicInteger()
        val serverFailure = AtomicReference<Throwable?>()
        val worker = Thread {
            try {
                while (!server.isClosed && responseCount.get() < 2) {
                    server.accept().use { socket ->
                        socket.soTimeout = 2_000
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))
                        val requestLine = reader.readLine() ?: return@use
                        if (requestLine.isBlank()) return@use
                        while (true) {
                            val header = reader.readLine() ?: break
                            if (header.isEmpty()) break
                        }
                        Thread.sleep(200)
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                            flush()
                        }
                        responseCount.incrementAndGet()
                    }
                }
            } catch (closed: SocketException) {
                if (!server.isClosed) serverFailure.set(closed)
            } catch (failure: Throwable) {
                serverFailure.set(failure)
            }
        }.apply {
            isDaemon = true
            name = "ping-repository-test-http-server"
            start()
        }

        try {
            PingRepository.reset()
            PingRepository.runPing(
                socksHost = "127.0.0.1",
                socksPort = server.localPort,
                useProxy = false,
                pingUrl = "http://127.0.0.1:${server.localPort}/generate_204",
            )

            val measured = PingRepository.pingState.value
            assertNull(measured.error)
            assertTrue("TCP connect timing should be recorded", measured.tcpConnectMs >= 0)
            assertTrue("HTTP response timing should include the delayed response", measured.httpResponseMs >= 150)
            assertTrue("the delayed HTTP measurement should differ from TCP connect", measured.httpResponseMs > measured.tcpConnectMs)
            assertEquals("TCP", measured.displayMetric)
            assertEquals(measured.tcpConnectMs, measured.displayLatencyMs)
            assertEquals(2, responseCount.get())
            assertNull(serverFailure.get())
        } finally {
            PingRepository.reset()
            server.close()
            worker.join(2_000)
        }
    }
}
