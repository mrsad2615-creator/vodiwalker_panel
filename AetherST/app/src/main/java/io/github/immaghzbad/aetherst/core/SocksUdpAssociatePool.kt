package io.github.immaghzbad.aetherst.core

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** A shared SOCKS UDP ASSOCIATE socket whose in-flight handshake can be interrupted by reset(). */
internal class SocksUdpAssociatePool(
    private val currentUpstream: () -> Pair<String, Int>,
    private val isRunning: () -> Boolean,
    private val connectTimeoutMs: () -> Int,
    private val establish: (socket: Socket, host: String, port: Int) -> AssociationAttempt,
    private val onEstablished: (relay: InetSocketAddress, key: String, reused: Long, established: Long) -> Unit = { _, _, _, _ -> },
) {
    internal data class AssociationAttempt(
        val relay: InetSocketAddress?,
        val multiplexUnsupported: Boolean = false,
    )

    private class InFlight(
        val key: String,
        val host: String,
        val port: Int,
        val generation: Long,
        val socket: Socket,
    ) {
        val completed = CountDownLatch(1)
        @Volatile var relay: InetSocketAddress? = null
    }

    private data class Selection(val flight: InFlight, val ownsEstablishment: Boolean)

    private val stateLock = Any()
    private var generation = 0L
    private var controlSocket: Socket? = null
    private var inFlight: InFlight? = null
    private var relayAddress: InetSocketAddress? = null
    private var upstreamKey = ""
    private var multiplexUnsupported = false

    val reuseCount = AtomicLong(0)
    val establishCount = AtomicLong(0)

    fun relayFor(): InetSocketAddress? {
        val (host, port) = currentUpstream()
        val key = "$host:$port"
        var staleFlight: InFlight? = null
        var staleControlSocket: Socket? = null
        var selection: Selection? = null

        synchronized(stateLock) {
            if (!isRunning() || multiplexUnsupported) return null

            val currentSocket = controlSocket
            val currentRelay = relayAddress
            if (
                currentSocket != null && currentRelay != null && key == upstreamKey &&
                currentSocket.isConnected && !currentSocket.isClosed
            ) {
                reuseCount.incrementAndGet()
                return currentRelay
            }

            val pending = inFlight
            if (pending != null && pending.key == key && pending.generation == generation) {
                selection = Selection(pending, ownsEstablishment = false)
            } else {
                staleFlight = pending
                staleControlSocket = controlSocket
                if (pending != null) generation++
                controlSocket = null
                relayAddress = null
                upstreamKey = ""
                val socket = Socket()
                val flight = InFlight(key, host, port, generation, socket)
                inFlight = flight
                selection = Selection(flight, ownsEstablishment = true)
            }
        }

        staleFlight?.let { flight -> flight.completed.countDown() }
        runCatching { staleFlight?.socket?.close() }
        runCatching { staleControlSocket?.close() }

        val selected = selection ?: return null
        if (!selected.ownsEstablishment) return awaitExisting(selected.flight)

        val flight = selected.flight
        val attempt = runCatching { establish(flight.socket, flight.host, flight.port) }
            .getOrElse { AssociationAttempt(relay = null) }
        var published = false
        synchronized(stateLock) {
            if (inFlight === flight) {
                inFlight = null
                val (latestHost, latestPort) = currentUpstream()
                if (
                    generation == flight.generation &&
                    latestHost == flight.host && latestPort == flight.port &&
                    isRunning()
                ) {
                    if (attempt.multiplexUnsupported) multiplexUnsupported = true
                    if (attempt.relay != null && flight.socket.isConnected && !flight.socket.isClosed) {
                        controlSocket = flight.socket
                        relayAddress = attempt.relay
                        upstreamKey = flight.key
                        flight.relay = attempt.relay
                        published = true
                    }
                }
            }
        }
        flight.completed.countDown()

        if (!published) {
            runCatching { flight.socket.close() }
            return null
        }

        val established = establishCount.incrementAndGet()
        runCatching { onEstablished(attempt.relay!!, flight.key, reuseCount.get(), established) }
        return attempt.relay
    }

    private fun awaitExisting(flight: InFlight): InetSocketAddress? {
        val completed = try {
            flight.completed.await(connectTimeoutMs().coerceAtLeast(1).toLong(), TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!completed || !isRunning()) return null
        return synchronized(stateLock) {
            if (
                generation == flight.generation && controlSocket === flight.socket &&
                relayAddress != null && !flight.socket.isClosed
            ) {
                reuseCount.incrementAndGet()
                relayAddress
            } else {
                null
            }
        }
    }

    /** Closes published and in-flight sockets without waiting for the SOCKS handshake to release a lock. */
    fun reset() = clear(resetUnsupported = false)

    fun onUpstreamChanged() = clear(resetUnsupported = true)

    private fun clear(resetUnsupported: Boolean) {
        val (control, pending) = synchronized(stateLock) {
            generation++
            val oldControl = controlSocket
            val oldPending = inFlight
            controlSocket = null
            inFlight = null
            relayAddress = null
            upstreamKey = ""
            if (resetUnsupported) multiplexUnsupported = false
            oldPending?.completed?.countDown()
            oldControl to oldPending
        }
        runCatching { control?.close() }
        runCatching { pending?.socket?.close() }
    }
}
