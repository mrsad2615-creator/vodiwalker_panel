package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.data.LogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.Locale

/**
 * Measures a specific core through its local SOCKS5 port: latency as the median of three small
 * HTTPS requests and throughput as a short download from Cloudflare's speed endpoint. Scout candidates
 * have their own pinned core/listener (not the live TUN's user-facing mux); AetherVpnService binds the app
 * process and publishes the VPN's physical underlay, while the app's UID is excluded from its own TUN. This
 * pins in-process probe sockets to the selected underlay; whether the external native core inherits that process
 * binding still needs on-device verification, so a passing probe alone does not prove its socket route.
 *
 * The throughput figure is the download's steady state, not its slow start: the clock and the
 * byte count both begin once TCP has been open for two round trips. On a 400 ms link a 1 MB
 * download spends its first second ramping up, and a figure taken over the whole download read
 * 2-3x lower than the link's real speed and moved by that much between runs of the same edge,
 * so the search ranked edges on noise. [measure] can also take a second sample on the same
 * connection for an edge that scored well enough to matter ([confirmAboveScore]); metered
 * pre-connect searches cap [maxDownloadRequests] at one so even a failed/short download cannot
 * trigger another request. Unmetered searches retain their existing confirmation and short-stream retry.
 *
 * The clients are kept per port (a fresh OkHttp client costs a thread pool and a TLS setup every
 * time; the heartbeat alone used to build one every 10 s), and the download reuses the warm
 * connection of the latency probes, so the throughput figure is the link's, not the handshakes'.
 */
object LinkProbe {
    data class Result(
        val latencyMs: Int,
        val kbps: Int,
        val ok: Boolean,
        val failures: Int = 0,
        /** Answered HTTP latency requests (1..3), used only as latency confidence. */
        val samples: Int = 1,
        /** Successful independent downloads that produced [kbps]; never inferred from [samples]. */
        val throughputSamples: Int = 0,
    )

    private const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
    private const val DOWN_URL = "https://speed.cloudflare.com/__down?bytes=%d"
    /** The download is cut off after this long whatever the size asked for; kbps comes from what arrived. */
    const val DOWNLOAD_WINDOW_NS = 6_000_000_000L
    /** The steady-state clock needs at least this long after slow start to mean anything. */
    private const val STEADY_MIN_NS = 1_200_000_000L
    /** Two consecutive answers this slow indicate a slow route; one can be a cold TLS/first-response outlier. */
    private const val SLOW_RTT_MS = 1_500
    /** A steady state faster than this is not waiting for the whole window (it costs data for nothing). */
    private const val STEADY_FAST_KBPS = 12_000
    private const val MAX_CACHED_CLIENTS = 48

    private val clients = ConcurrentHashMap<String, OkHttpClient>()
    private val STEADY_FMT = java.text.DecimalFormat("0.0", java.text.DecimalFormatSymbols(java.util.Locale.ROOT))

    private fun client(port: Int, callTimeoutSec: Long): OkHttpClient {
        val key = "$port:$callTimeoutSec"
        clients[key]?.let { return it }
        if (clients.size >= MAX_CACHED_CLIENTS) {
            val old = clients.keys.toList()
            for (k in old) clients.remove(k)?.let { shutdown(it) }
        }
        val c = OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port)))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(callTimeoutSec, TimeUnit.SECONDS)
            .callTimeout(callTimeoutSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        clients[key] = c
        return c
    }

    private fun shutdown(c: OkHttpClient) {
        runCatching { c.connectionPool.evictAll() }
        runCatching { c.dispatcher.executorService.shutdown() }
    }

    /**
     * Run a request asynchronously so coroutine deadlines and user cancellation actually cancel the socket. A blocking
     * Call.execute() on Dispatchers.IO kept a cancelled search alive until OkHttp's full read timeout, holding its probe
     * core and the controller's start gate while the user was already trying to stop or reconnect.
     *
     * The response is consumed on OkHttp's I/O callback thread. In particular, the tiny latency response body is drained
     * before closing so the next sample can reuse the TLS connection instead of paying a fresh handshake each time.
     */
    private suspend fun <T> executeCancellable(
        client: OkHttpClient,
        request: Request,
        consume: (Call, Response) -> T,
    ): T = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        if (!continuation.isActive) return@suspendCancellableCoroutine
        try {
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWith(kotlin.Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    if (!continuation.isActive) {
                        response.close()
                        return
                    }
                    val result = try {
                        response.use { kotlin.Result.success(consume(call, it)) }
                    } catch (e: Throwable) {
                        kotlin.Result.failure(e)
                    }
                    if (continuation.isActive) continuation.resumeWith(result)
                }
            })
        } catch (e: Exception) {
            if (continuation.isActive) continuation.resumeWith(kotlin.Result.failure(e))
        }
    }

    /** A small successful response is drained to EOF so OkHttp can reuse its connection for the next sample. */
    private fun responseAnswered(response: Response): Boolean {
        val answered = response.isSuccessful || response.code in 300..399
        if (answered) response.body?.bytes()
        return answered
    }

    /** Drops the cached clients (a core on that port is gone; its pooled connections are dead anyway). */
    fun forgetPort(port: Int) {
        for (k in clients.keys.toList()) {
            if (k.startsWith("$port:")) clients.remove(k)?.let { shutdown(it) }
        }
    }

    /** True when something accepts TCP on 127.0.0.1:[port]. */
    fun portOpen(port: Int): Boolean = try {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 400) }
        true
    } catch (_: Exception) {
        false
    }

    /** One small HTTPS request through 127.0.0.1:[port]: the round-trip in ms, -1 when nothing answered. */
    suspend fun ping(port: Int, tag: String, timeoutSec: Int = 4, retryOnFailure: Boolean = true): Int = withContext(Dispatchers.IO) {
        val c = client(port, timeoutSec.toLong())
        suspend fun once(): Int {
            val t0 = System.nanoTime()
            val ok = try {
                executeCancellable(c, Request.Builder().url(TRACE_URL).build()) { _, response ->
                    responseAnswered(response)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            return if (ok) ((System.nanoTime() - t0) / 1_000_000L).toInt() else -1
        }
        var rtt = once()
        if (rtt < 0) {
            // A connection pooled for this port may belong to a core that was replaced on it (the pool outlives the
            // core: 1.18.0 log, "validate: no answer through 127.0.0.1:1820" three times on a core whose HTTP proxy
            // carried Psiphon's handshake). Always drop it; latency-sensitive watchdogs may leave the fresh retry to
            // their next tick instead of blocking this one for a second full timeout window.
            runCatching { c.connectionPool.evictAll() }
            if (retryOnFailure) rtt = once()
        }
        if (rtt < 0) LogRepository.i("[LinkProbe] $tag: no answer through 127.0.0.1:$port")
        rtt
    }

    suspend fun measure(port: Int,
         downloadBytes: Int,
         tag: String,
         confirmAboveScore: Float? = null,
         callTimeoutSec: Long = 12,
         windowNs: Long = DOWNLOAD_WINDOW_NS,
        gate: (suspend (latencyMs: Int) -> Boolean)? = null,
         maxDownloadRequests: Int = 3,
         minimumThroughputSamples: Int = 1): Result = withContext(Dispatchers.IO) {
        val c = client(port, callTimeoutSec)
        val ctx = currentCoroutineContext()
        try {
            // Three small requests share one drained keep-alive connection. Do not declare a route slow on one
            // cold TLS/first-response outlier: require two consecutive slow answers (or two failures) before cutting
            // the latency check short. This prevents a good, high-throughput route from being discarded on its first
            // 1.5-3 s connection setup while the warm samples are fast.
            val samples = ArrayList<Int>(3)
            var failures = 0
            var consecutiveSlowReplies = 0
            for (i in 0 until 3) {
                if (!ctx.isActive) return@withContext Result(-1, -1, false, failures)
                val t0 = System.nanoTime()
                val ok = try {
                    executeCancellable(c, Request.Builder().url(String.format(Locale.ROOT, DOWN_URL, 1000)).build()) { _, response ->
                        responseAnswered(response)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
                if (ok) {
                    val rtt = ((System.nanoTime() - t0) / 1_000_000L).toInt()
                    samples += rtt
                    consecutiveSlowReplies = if (rtt >= SLOW_RTT_MS) consecutiveSlowReplies + 1 else 0
                } else {
                    failures += 1
                    consecutiveSlowReplies = 0
                }
                if (shouldStopLatencySampling(consecutiveSlowReplies, failures)) break
            }
            if (samples.isEmpty()) {
                // The speed endpoint did not answer: one try against the trace endpoint before calling the link dead.
                val t0 = System.nanoTime()
                val ok = try {
                    executeCancellable(c, Request.Builder().url(TRACE_URL).build()) { _, response ->
                        responseAnswered(response)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
                if (ok) samples += ((System.nanoTime() - t0) / 1_000_000L).toInt()
            }
            if (samples.isEmpty()) {
                LogRepository.i("[Scout] $tag: no answer through 127.0.0.1:$port")
                return@withContext Result(-1, -1, false, failures)
            }
            val sorted = samples.sorted()
            val best = sorted[sorted.size / 2]
            // More failures than answers is not a measurement of the link: 1 answer out of 4 (the 1.18.2 log:
            // "median of 1, failed=3" at 591 ms) must not be adopted as a session or beat the live link.
            if (failures > samples.size) {
                LogRepository.i("[Scout] $tag via 127.0.0.1:$port -> $failures of ${failures + samples.size} probes failed -> not a measurement")
                return@withContext Result(-1, -1, false, failures, samples.size)
            }
            // Two-phase measuring: the agent may cut an edge here, before it pays for a download — a link whose
            // round trip is already far behind the live one is not going to win on throughput.
            if (gate != null && !gate(best)) {
                LogRepository.i("[Scout] $tag via 127.0.0.1:$port -> latency=${best}ms (median of ${samples.size}, failed=$failures) gated: no download")
                return@withContext Result(best, -1, true, failures, samples.size)
            }
            var kbps = -1
            var steadySecs = 0.0
            var samplesTaken = 0
            val throughputSamples = ArrayList<Int>(3)
            // Ordinarily the second warm-connection download confirms only a contender; a live handoff may require
            // repeated downloads regardless of the first score. The caller's request limit still caps all attempts.
            var bytes = downloadBytes
            var downloadRequests = 0
            val requestLimit = maxDownloadRequests.coerceAtLeast(0)
            val minimumSampleCount = minimumThroughputSamples.coerceAtLeast(1)
            // A strict handoff can spend the remaining request budget to recover from one failed sample and still
            // collect two successful independent downloads. The ordinary pre-connect measurement remains two rounds.
            val maxRounds = if (minimumSampleCount > 1) requestLimit else 2
            for (round in 0 until maxRounds) {
                // A cancelled search or exhausted request budget must not keep downloading.
                if (!ctx.isActive || !hasDownloadRequestBudget(downloadRequests, requestLimit)) break
                downloadRequests += 1
                val r = download(c, bytes, best.toLong(), { ctx.isActive }, windowNs)
                if (r == null) {
                    // A stream that broke mid-download can use one smaller retry, if the caller's data budget allows it.
                    if (round == 0 && bytes > 150_000 && ctx.isActive && hasDownloadRequestBudget(downloadRequests, requestLimit)) {
                        bytes = bytes / 2
                        downloadRequests += 1
                        LogRepository.i("[Scout] $tag: download stream broke -> retrying with ${bytes / 1000} KB")
                        val again = download(c, bytes, best.toLong(), { ctx.isActive }, windowNs)
                        if (again != null) {
                            samplesTaken += 1
                            throughputSamples += again.kbps
                            kbps = representativeKbps(throughputSamples)
                            steadySecs = maxOf(steadySecs, again.steadySecs)
                        }
                    }
                    continue
                }
                samplesTaken += 1
                throughputSamples += r.kbps
                kbps = representativeKbps(throughputSamples)
                steadySecs = maxOf(steadySecs, r.steadySecs)
                if (needsMoreThroughputSamples(samplesTaken, minimumSampleCount)) continue
                if (round > 0 || confirmAboveScore == null) break
                // Not a contender, or already clearly fast: a second download would cost data for nothing.
                if (score(best, kbps) < confirmAboveScore || kbps >= STEADY_FAST_KBPS) break
            }
            if (samplesTaken == 0) {
                if (ctx.isActive) LogRepository.w("[Scout] $tag: download test failed through 127.0.0.1:$port")
                else LogRepository.i("[Scout] $tag: download cut short (the search ended)")
            } else {
                LogRepository.i(
                    "[Scout] $tag via 127.0.0.1:$port -> latency=${best}ms (median of ${samples.size}, failed=$failures) " +
                        "kbps=$kbps (steady ${STEADY_FMT.format(steadySecs)}s, ${if (samplesTaken > 1) "median of $samplesTaken" else "1 sample"})",
                )
            }
            Result(best, kbps, true, failures, samples.size, samplesTaken)
        } finally {
            // Keep the client (pooled) but drop its idle connections: a probe port is gone in a moment.
            runCatching { c.connectionPool.evictAll() }
        }
    }

    /** A lone cold/slow response is inconclusive; stop only after two slow answers or two failed latency requests. */
    internal fun shouldStopLatencySampling(consecutiveSlowReplies: Int, failedRequests: Int): Boolean =
        consecutiveSlowReplies >= 2 || failedRequests >= 2

    /** True while another HTTP download request fits within the caller's per-candidate budget. */
    internal fun hasDownloadRequestBudget(requestsMade: Int, requestLimit: Int): Boolean = requestsMade < requestLimit

    /** A live handoff may require multiple successful downloads; latency samples never satisfy this count. */
    internal fun needsMoreThroughputSamples(samplesTaken: Int, minimumSamples: Int): Boolean =
        samplesTaken < minimumSamples.coerceAtLeast(1)

    /** A burst-resistant center estimate for the short steady-state download samples. */
    internal fun representativeKbps(samples: List<Int>): Int {
        val valid = samples.filter { it > 0 }.sorted()
        if (valid.isEmpty()) return -1
        val mid = valid.size / 2
        return if (valid.size % 2 == 1) valid[mid]
        else ((valid[mid - 1].toLong() + valid[mid].toLong()) / 2L).toInt()
    }

    private class Download(val kbps: Int, val steadySecs: Double)

    /**
     * One download through the warm client; null when the endpoint did not answer. The rate is taken over the
     * part of the download that ran after TCP had been open for two round trips ([latencyMs]): before that
     * the connection is still in slow start and the figure says more about the ramp than about the link.
     * The connection setup (SOCKS, TCP, TLS through the tunnel) is latency, already measured, and is never
     * charged to the throughput; when the steady part is too short to trust the whole download is used.
     */
    private suspend fun download(
        c: OkHttpClient,
        bytes: Int,
        latencyMs: Long,
        alive: () -> Boolean = { true },
        windowNs: Long = DOWNLOAD_WINDOW_NS,
    ): Download? = try {
        executeCancellable(
            c,
            Request.Builder().url(String.format(Locale.ROOT, DOWN_URL, bytes)).build(),
        ) { call, response ->
            val body = response.body
            if (!response.isSuccessful || body == null) {
                null
            } else {
                var total = 0L
                var steadyBytes = 0L
                var firstByteAt = 0L
                var steadyAt = 0L
                var endAt = 0L
                var ok = true
                val source = body.byteStream()
                val buf = ByteArray(64 * 1024)
                while (true) {
                    if (!alive()) {
                        ok = false
                        call.cancel()
                        break
                    }
                    val n = source.read(buf)
                    if (n < 0) break
                    if (firstByteAt == 0L) {
                        firstByteAt = System.nanoTime()
                        steadyAt = firstByteAt + latencyMs * 2_000_000L
                    }
                    total += n
                    endAt = System.nanoTime()
                    if (endAt >= steadyAt) steadyBytes += n
                    if (endAt - firstByteAt > windowNs) break
                }
                if (!ok || firstByteAt == 0L || total <= 0) {
                    null
                } else {
                    val steadyNs = endAt - steadyAt
                    val wholeSecs = (endAt - firstByteAt) / 1e9
                    val steadySecs: Double
                    val kbps: Int
                    if (steadyNs >= STEADY_MIN_NS && steadyBytes > 0) {
                        steadySecs = steadyNs / 1e9
                        kbps = ((steadyBytes * 8) / 1000.0 / steadySecs).toInt()
                    } else if (wholeSecs > 0.05) {
                        steadySecs = 0.0
                        kbps = ((total * 8) / 1000.0 / wholeSecs).toInt()
                    } else {
                        // Too short to be a measurement at all: one round trip worth of data, report it as such.
                        steadySecs = 0.0
                        kbps = ((total * 8) / 1000.0 / maxOf(wholeSecs, 0.05)).toInt()
                    }
                    Download(kbps, steadySecs)
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        LogRepository.i("[Scout] download test failed: ${e.localizedMessage}")
        null
    }

    /**
     * 0..1 — throughput carries more weight than latency; both saturate so one huge number cannot
     * dominate. Every failed request of the three costs 15%: a link that drops packets is not strong.
     */
    fun score(latencyMs: Int, kbps: Int, failures: Int = 0): Float {
        if (latencyMs < 0) return 0f
        // Throughput rises on a log curve (400 kb/s -> 0, 4 Mb/s -> 0.55, 30 Mb/s -> 1): an edge that delivers
        // 19-30 Mb/s clearly beats one at 4 Mb/s, where the old linear scale (full at 4 Mb/s) read both as "full"
        // and let latency alone decide (a 582 ms / 30 Mb/s edge lost to a 398 ms / 4 Mb/s one).
        val tp = if (kbps < 0) 0.15f else (Math.log(1.0 + kbps / TP_FLOOR_KBPS) / Math.log(1.0 + TP_FULL_KBPS / TP_FLOOR_KBPS)).toFloat().coerceIn(0f, 1f)
        val lat = (1f - (latencyMs.toFloat() / 900f).coerceIn(0f, 1f))
        val loss = 1f - 0.15f * failures.coerceIn(0, 3)
        return ((0.65f * tp + 0.35f * lat) * loss).coerceIn(0f, 1f)
    }

    /** Throughput at or above this is "full" for the score (the WARP edges reach 20-30 Mbit/s on a good link). */
    const val TP_FULL_KBPS = 30_000f

    /** Throughput at or below this scores nothing on the throughput axis. */
    const val TP_FLOOR_KBPS = 400f
}
