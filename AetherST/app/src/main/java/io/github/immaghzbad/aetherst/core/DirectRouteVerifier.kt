package io.github.immaghzbad.aetherst.core

import android.net.Network
import io.github.immaghzbad.aetherst.shared.data.IpInfoRepository
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

object DirectRouteVerifier {
    private data class ExitInfo(
        val ip: String,
        val countryCode: String,
    )

    // A direct-route check is network-wide; do not repeat it or retain a destination/domain as a lookup key.
    private const val NETWORK_COOLDOWN_MS = 300_000L
    private const val GLOBAL_COOLDOWN_MS = 3_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private fun nowMillis(): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
    private val lastVerifiedAt = ConcurrentHashMap<Network, Long>()
    private val inFlight = ConcurrentHashMap.newKeySet<Network>()
    private val lastApiRequestAt = AtomicLong(0)
    private val apiMutex = Mutex()
    private val clientCache = ConcurrentHashMap<javax.net.SocketFactory, okhttp3.OkHttpClient>()

    fun verify(network: Network, networkType: String) {
        val now = nowMillis()
        if (now - (lastVerifiedAt[network] ?: 0L) < NETWORK_COOLDOWN_MS) return
        if (!inFlight.add(network)) return

        scope.launch {
            try {
                apiMutex.withLock {
                    val waitMs = GLOBAL_COOLDOWN_MS - (nowMillis() - lastApiRequestAt.get())
                    if (waitMs > 0) delay(waitMs.milliseconds)
                    lastApiRequestAt.set(nowMillis())
                }
                val direct = fetchIpWhoIs(network) ?: fetchIpApi(network)
                if (direct == null) {
                    LogRepository.w("[DirectVerify] FAILED network=$networkType reason=api_unavailable", "DirectVerify")
                    return@launch
                }

                var tunnel = IpInfoRepository.ipInfo.value
                repeat(10) {
                    if (tunnel.ip.isNotEmpty()) return@repeat
                    delay(500.milliseconds)
                    tunnel = IpInfoRepository.ipInfo.value
                }
                val result = when {
                    tunnel.ip.isEmpty() -> "DIRECT_API_CONFIRMED"
                    direct.ip != tunnel.ip -> "DIRECT_CONFIRMED"
                    else -> "ROUTE_MISMATCH"
                }
                LogRepository.i(
                    "[DirectVerify] $result network=$networkType directCountry=${direct.countryCode.ifEmpty { "--" }} tunnelCountry=${tunnel.country.ifEmpty { "Unknown" }}",
                    "DirectVerify"
                )
            } catch (_: Exception) {
                LogRepository.w("[DirectVerify] FAILED network=$networkType reason=request_error", "DirectVerify")
            } finally {
                lastVerifiedAt[network] = nowMillis()
                inFlight.remove(network)
            }
        }
    }

    private fun fetchIpWhoIs(network: Network): ExitInfo? {
        return fetch(network, "https://ipwho.is/") { json ->
            if (!json.optBoolean("success", true)) return@fetch null
            val ip = json.optString("ip", "")
            if (ip.isEmpty()) return@fetch null
            ExitInfo(
                ip = ip,
                countryCode = json.optString("country_code", ""),
            )
        }
    }

    private fun fetchIpApi(network: Network): ExitInfo? {
        return fetch(network, "https://ipapi.co/json/") { json ->
            val ip = json.optString("ip", "")
            if (ip.isEmpty()) return@fetch null
            ExitInfo(
                ip = ip,
                countryCode = json.optString("country_code", ""),
            )
        }
    }

    private fun fetch(network: Network, endpoint: String, parser: (JSONObject) -> ExitInfo?): ExitInfo? {
        return try {
            val client = clientCache.getOrPut(network.socketFactory) {
                NetworkClient.instance.newBuilder()
                    .socketFactory(network.socketFactory)
                    .connectTimeout(6000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .readTimeout(6000, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .build()
            }

            val request = Request.Builder()
                .url(endpoint)
                .header("User-Agent", "AetherST/DirectRouteVerifier")
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string() ?: return null
                    parser(JSONObject(body))
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
