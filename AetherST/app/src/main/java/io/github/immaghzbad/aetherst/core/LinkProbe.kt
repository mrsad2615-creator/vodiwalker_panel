package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.data.LogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Measures a link through its local SOCKS5 port: latency as the best of three small
 * HTTPS requests and throughput as a short download from Cloudflare's speed endpoint.
 * Both go through the tunnel (SOCKS with remote DNS), so the numbers are what the user gets.
 */
object LinkProbe {

    data class Result(val latencyMs: Int, val kbps: Int, val ok: Boolean)

    private const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
    private const val DOWN_URL = "https://speed.cloudflare.com/__down?bytes=%d"

    private fun client(port: Int, callTimeoutSec: Long): OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port)))
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(callTimeoutSec, TimeUnit.SECONDS)
        .callTimeout(callTimeoutSec, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private fun shutdown(c: OkHttpClient) {
        runCatching { c.connectionPool.evictAll() }
        runCatching { c.dispatcher.executorService.shutdown() }
    }

    /** True when something accepts TCP on 127.0.0.1:[port]. */
    fun portOpen(port: Int): Boolean = try {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 400) }
        true
    } catch (_: Exception) {
        false
    }

    suspend fun measure(port: Int, downloadBytes: Int, tag: String): Result = withContext(Dispatchers.IO) {
        val trace = client(port, 5)
        val down = client(port, 9)
        try {
            var best = -1
            repeat(3) {
                val t0 = System.nanoTime()
                val ok = runCatching {
                    trace.newCall(Request.Builder().url(TRACE_URL).build()).execute().use { resp ->
                        resp.isSuccessful || resp.code in 300..399
                    }
                }.getOrDefault(false)
                if (ok) {
                    val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt()
                    if (best < 0 || ms < best) best = ms
                }
            }
            if (best < 0) {
                LogRepository.i("[Scout] $tag: no answer through 127.0.0.1:$port")
                return@withContext Result(-1, -1, false)
            }
            var kbps = -1
            runCatching {
                val t0 = System.nanoTime()
                down.newCall(Request.Builder().url(String.format(DOWN_URL, downloadBytes)).build()).execute().use { resp ->
                    val body = resp.body
                    if (resp.isSuccessful && body != null) {
                        val source = body.byteStream()
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = source.read(buf)
                            if (n < 0) break
                            total += n
                        }
                        val secs = (System.nanoTime() - t0) / 1e9
                        if (secs > 0.05 && total > 0) kbps = ((total * 8) / 1000.0 / secs).toInt()
                    }
                }
            }.onFailure { LogRepository.w("[Scout] $tag: download test failed: ${it.localizedMessage}") }
            LogRepository.i("[Scout] $tag via 127.0.0.1:$port -> latency=${best}ms kbps=$kbps")
            Result(best, kbps, true)
        } finally {
            shutdown(trace)
            shutdown(down)
        }
    }

    /** 0..1 — throughput carries more weight than latency; both saturate so one huge number cannot dominate. */
    fun score(latencyMs: Int, kbps: Int): Float {
        if (latencyMs < 0) return 0f
        val tp = if (kbps < 0) 0.15f else (kbps.toFloat() / 5_000f).coerceIn(0f, 1f)
        val lat = (1f - (latencyMs.toFloat() / 900f).coerceIn(0f, 1f))
        return (0.65f * tp + 0.35f * lat).coerceIn(0f, 1f)
    }
}
