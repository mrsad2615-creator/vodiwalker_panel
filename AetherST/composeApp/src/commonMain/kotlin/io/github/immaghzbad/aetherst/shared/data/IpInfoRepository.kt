package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.core.NetworkClient
import io.github.immaghzbad.aetherst.shared.model.IpInfoProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import kotlinx.serialization.json.*
import java.net.InetSocketAddress
import java.net.Proxy
import kotlin.time.Duration.Companion.milliseconds

object IpInfoRepository {
    private val _ipInfo = MutableStateFlow(IpInfo())
    val ipInfo: StateFlow<IpInfo> = _ipInfo.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = kotlinx.coroutines.sync.Mutex()

    /** Lookups run here: the first answer wins and the slow services are cancelled, never awaited in turn. */
    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    data class ExitCountry(val ip: String, val countryCode: String, val source: String)

    /**
     * How many IP services are raced at once. Direct lookups are free for the tunnel; through the tunnel every
     * extra service is one more request the link has just been asked to carry (and the losers of a race keep
     * downloading in the background, since a blocking socket cannot be interrupted), so only two are raced there.
     */
    private const val DIRECT_SOURCES = 5
    private const val PROXY_SOURCES = 2
    private const val EXIT_SOURCES = 2
    private const val EXIT_TIMEOUT_MS: Long = 10_000L
    /** The exit of a tunnel does not change within a session: one lookup per proxy endpoint per [EXIT_CACHE_TTL_MS]. */
    private const val EXIT_CACHE_TTL_MS: Long = 2 * 60_000L
    /** A tunnel lookup younger than this answers every queued caller (see fetchIpInfo). */
    private const val TUNNEL_LOOKUP_FRESH_MS = 10_000L
    private data class ProxyEndpointKey(val host: String, val port: Int)
    private data class LookupKey(val endpoint: ProxyEndpointKey?, val provider: IpInfoProvider)
    private data class ExitCacheEntry(val key: ProxyEndpointKey, val atMs: Long, val result: ExitCountry)
    private enum class LookupStart { STALE, REUSE, START }

    @Volatile private var stateGeneration = 0L
    @Volatile private var exitCacheGeneration = 0L
    @Volatile private var exitCache: ExitCacheEntry? = null
    @Volatile private var visibleLookupKey: LookupKey? = null
    @Volatile private var lastTunnelOkKey: LookupKey? = null

    private val geoProviders = setOf(
        IpInfoProvider.IPSB,
        IpInfoProvider.IPWHOIS,
        IpInfoProvider.FREEIPAPI,
        IpInfoProvider.GEOJS,
        IpInfoProvider.REALLYFREE,
        IpInfoProvider.GEOIPLOOKUP,
        IpInfoProvider.FREE_FREEIPAPI,
        IpInfoProvider.IFCONFIG,
        IpInfoProvider.IPINFO
    )

    private fun directSources(): List<Pair<IpInfoProvider, () -> IpInfo?>> = listOf(
        IpInfoProvider.IPSB to ::tryDirectIpSb,
        IpInfoProvider.IPWHOIS to ::tryDirectIpWhoIs,
        IpInfoProvider.FREEIPAPI to ::tryDirectFreeIpApi,
        IpInfoProvider.GEOJS to ::tryDirectGeojs,
        IpInfoProvider.REALLYFREE to ::tryDirectReallyFree,
        IpInfoProvider.GEOIPLOOKUP to ::tryDirectGeoIpLookup,
        IpInfoProvider.FREE_FREEIPAPI to ::tryDirectFreeFreeIpApi,
        IpInfoProvider.IPIFY to ::tryDirectIpify,
        IpInfoProvider.IFCONFIG to ::tryDirectIfconfig,
        IpInfoProvider.IPINFO to ::tryDirectIpinfoIo
    )

    private fun proxySources(socksHost: String, socksPort: Int): List<Pair<IpInfoProvider, () -> IpInfo?>> = listOf(
        IpInfoProvider.IPSB to { tryViaProxyIpSb(socksHost, socksPort) },
        IpInfoProvider.IPWHOIS to { tryViaProxyIpWhoIs(socksHost, socksPort) },
        IpInfoProvider.FREEIPAPI to { tryViaProxyFreeIpApi(socksHost, socksPort) },
        IpInfoProvider.GEOJS to { tryViaProxyGeojs(socksHost, socksPort) },
        IpInfoProvider.REALLYFREE to { tryViaProxyReallyFree(socksHost, socksPort) },
        IpInfoProvider.GEOIPLOOKUP to { tryViaProxyGeoIpLookup(socksHost, socksPort) },
        IpInfoProvider.FREE_FREEIPAPI to { tryViaProxyFreeFreeIpApi(socksHost, socksPort) },
        IpInfoProvider.IPIFY to { tryViaProxyIpify(socksHost, socksPort) },
        IpInfoProvider.IFCONFIG to { tryViaProxyIfconfig(socksHost, socksPort) },
        IpInfoProvider.IPINFO to { tryViaProxyIpinfoIo(socksHost, socksPort) },
        IpInfoProvider.AMAZON to { tryViaProxyAmazon(socksHost, socksPort) }
    )

    suspend fun fetchExitCountry(socksHost: String = "127.0.0.1", socksPort: Int = 1819, useProxy: Boolean = true): ExitCountry? {
        // The dashboard, the connect flow and the measurement row all ask for the same exit within seconds of each
        // other: the first answer is reused instead of racing the services (and loading the fresh tunnel) again.
        val endpointKey = socksHost.toEndpointHost().let { ProxyEndpointKey(it, socksPort) }
        val (cacheGeneration, cachedResult) = synchronized(this) {
            val cached = if (useProxy) {
                exitCache?.takeIf {
                    it.key == endpointKey && System.currentTimeMillis() - it.atMs < EXIT_CACHE_TTL_MS
                }?.result
            } else null
            exitCacheGeneration to cached
        }
        if (cachedResult != null) {
            if (!useProxy || cacheGeneration == exitCacheGeneration) return cachedResult
            return null
        }
        val base = if (useProxy) proxySources(socksHost, socksPort) else directSources()
        val ordered = base.filter { geoProviders.contains(it.first) }.shuffled().take(EXIT_SOURCES)
        val named: Pair<IpInfoProvider, IpInfo?>? = withTimeoutOrNull(EXIT_TIMEOUT_MS) { firstAnswer(ordered) }
        if (named == null) return null
        val result = named.second
        if (result == null) return null
        val code = result.countryCode.trim().uppercase()
        val ip = result.ip.trim()
        if (ip.isEmpty() || code.isEmpty()) return null
        val via = named.first.rawValue
        LogRepository.i("Exit country lookup via $via completed ($code)", "IpWhois")
        val answer = ExitCountry(ip, code, via)
        if (useProxy) {
            val stored = synchronized(this) {
                if (cacheGeneration != exitCacheGeneration) false
                else {
                    exitCache = ExitCacheEntry(endpointKey, System.currentTimeMillis(), answer)
                    true
                }
            }
            if (!stored) return null
        }
        return answer
    }

    /** The last tunnel lookup that answered, and when: callers queued behind it take its answer instead of asking again. */
    @Volatile private var lastTunnelOkAt = 0L

    suspend fun fetchIpInfo(socksHost: String = "127.0.0.1", socksPort: Int = 1819, useProxy: Boolean = true, provider: IpInfoProvider = IpInfoProvider.AUTO) {
        val endpointKey = if (useProxy) ProxyEndpointKey(socksHost.toEndpointHost(), socksPort) else null
        val lookupKey = LookupKey(endpointKey, provider)
        // Capture before waiting for the mutex: a reset while this request is queued must invalidate it too.
        val requestGeneration = stateGeneration
        mutex.lock()
        try {
            when (beginLookup(requestGeneration, lookupKey, useProxy)) {
                LookupStart.STALE -> return
                LookupStart.REUSE -> {
                    if (!isCurrentLookup(requestGeneration, lookupKey)) return
                    LogRepository.i("Tunnel IP lookup was ${(System.currentTimeMillis() - lastTunnelOkAt) / 1000}s ago; reusing the current endpoint result", "IpWhois")
                    return
                }
                LookupStart.START -> Unit
            }
            withContext(Dispatchers.Default) {
                if (!isCurrentLookup(requestGeneration, lookupKey)) return@withContext
                if (!useProxy) {
                    LogRepository.i("Querying public IP (direct)...", "IpWhois")
                    val result = fetchParallelDirect(provider)
                    if (result != null) {
                        if (publishLookupResult(requestGeneration, lookupKey, result, useProxy = false)) {
                            LogRepository.i("Direct IP lookup completed (${result.country})", "IpWhois")
                        }
                        return@withContext
                    }
                } else {
                    delay(300.milliseconds)
                    for (attempt in 1..3) {
                        if (!isCurrentLookup(requestGeneration, lookupKey)) return@withContext
                        LogRepository.i("Querying public IP via tunnel attempt $attempt...", "IpWhois")
                        val result = fetchParallelViaProxy(socksHost, socksPort, provider)
                        if (result != null) {
                            if (publishLookupResult(requestGeneration, lookupKey, result, useProxy = true)) {
                                LogRepository.i("Tunnel IP lookup completed (${result.country})", "IpWhois")
                            }
                            return@withContext
                        }
                        if (attempt < 3) delay((1000L * attempt).milliseconds)
                    }
                    if (!isCurrentLookup(requestGeneration, lookupKey)) return@withContext
                    LogRepository.w("SOCKS proxy lookup failed after all attempts.", "IpWhois")
                }
                if (!isCurrentLookup(requestGeneration, lookupKey)) return@withContext
                LogRepository.w("${if (useProxy) "SOCKS proxy" else "Direct"} IP lookup failed after all attempts.", "IpWhois")
                publishLookupFailure(requestGeneration, lookupKey, useProxy)
            }
        } finally {
            mutex.unlock()
        }
    }

    private fun beginLookup(generation: Long, key: LookupKey, useProxy: Boolean): LookupStart = synchronized(this) {
        if (generation != stateGeneration) return@synchronized LookupStart.STALE
        if (!useProxy) {
            lastTunnelOkKey = null
            exitCacheGeneration++
            exitCache = null
        }
        if (useProxy && visibleLookupKey == key && lastTunnelOkKey == key &&
            System.currentTimeMillis() - lastTunnelOkAt < TUNNEL_LOOKUP_FRESH_MS && _ipInfo.value.ip.isNotEmpty()
        ) {
            return@synchronized LookupStart.REUSE
        }
        if (visibleLookupKey != key) {
            // Never leave the previous route's address on screen while a new egress is being checked.
            visibleLookupKey = key
            _ipInfo.value = IpInfo(isLoading = true)
        } else {
            _ipInfo.value = _ipInfo.value.copy(isLoading = true, error = null)
        }
        LookupStart.START
    }

    private fun isCurrentLookup(generation: Long, key: LookupKey): Boolean = synchronized(this) {
        generation == stateGeneration && visibleLookupKey == key
    }

    private fun publishLookupResult(generation: Long, key: LookupKey, result: IpInfo, useProxy: Boolean): Boolean = synchronized(this) {
        if (generation != stateGeneration || visibleLookupKey != key) return@synchronized false
        _ipInfo.value = result
        if (useProxy) {
            lastTunnelOkAt = System.currentTimeMillis()
            lastTunnelOkKey = key
        }
        true
    }

    private fun publishLookupFailure(generation: Long, key: LookupKey, useProxy: Boolean): Boolean = synchronized(this) {
        if (generation != stateGeneration || visibleLookupKey != key) return@synchronized false
        val previous = _ipInfo.value
        _ipInfo.value = if (previous.ip.isNotEmpty()) {
            previous.copy(isLoading = false, error = null)
        } else {
            previous.copy(
                isLoading = false,
                error = if (useProxy) "Proxy Lookup Failed" else "Direct Lookup Failed",
            )
        }
        true
    }

    private suspend fun fetchParallelDirect(provider: IpInfoProvider = IpInfoProvider.AUTO): IpInfo? {
        val all = directSources()
        val ordered = if (provider == IpInfoProvider.AUTO) all.shuffled().take(DIRECT_SOURCES) else all.filter { it.first == provider }
        return firstAnswer(ordered)?.second
    }

    /**
     * Starts every source at once and returns the first answer; the rest are cancelled. (They used to be awaited
     * in list order, so one slow service held the result back for its whole timeout.)
     */
    private suspend fun firstAnswer(sources: List<Pair<IpInfoProvider, () -> IpInfo?>>): Pair<IpInfoProvider, IpInfo>? {
        if (sources.isEmpty()) return null
        val answers = Channel<Pair<IpInfoProvider, IpInfo?>>(Channel.UNLIMITED)
        val jobs = sources.map { (provider, src) ->
            fetchScope.launch {
                val r = try {
                    src()
                } catch (_: Throwable) {
                    null
                }
                answers.trySend(provider to r)
            }
        }
        try {
            var failures = 0
            while (failures < sources.size) {
                val (provider, r) = answers.receive()
                if (r != null) return provider to r
                failures++
            }
            return null
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    private suspend fun fetchParallelViaProxy(socksHost: String, socksPort: Int, provider: IpInfoProvider = IpInfoProvider.AUTO): IpInfo? {
        val all = proxySources(socksHost, socksPort)
        // Through the tunnel only a few services are raced: each one is traffic on a link that has just come up.
        val ordered = if (provider == IpInfoProvider.AUTO) all.shuffled().take(PROXY_SOURCES) else all.filter { it.first == provider }
        return firstAnswer(ordered)?.second
    }

    private fun tryViaProxyIpSb(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder()
                .proxy(proxy)
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()

            val request = Request.Builder()
                .url("https://api.ip.sb/geoip")
                .header("User-Agent", "Mozilla/5.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""

                    if (ip.isNotEmpty()) {
                        LogRepository.i("Geo-data lookup via ip.sb completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("ip.sb via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyIpify(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder()
                .proxy(proxy)
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()

            val request = Request.Builder()
                .url("https://api.ipify.org?format=json")
                .header("User-Agent", "Mozilla/5.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""

                    if (ip.isNotEmpty()) {
                        LogRepository.i("IP lookup via ipify completed", "IpWhois")
                        IpInfo(ip, "Unknown", "", getFlagEmoji(""), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("ipify via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyIfconfig(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder()
                .proxy(proxy)
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()

            val request = Request.Builder()
                .url("https://ifconfig.me/all.json")
                .header("User-Agent", "Mozilla/5.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip_addr"]?.jsonPrimitive?.content ?: ""
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""

                    if (ip.isNotEmpty()) {
                        LogRepository.i("IP lookup via ifconfig completed", "IpWhois")
                        IpInfo(ip, "Unknown", countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("ifconfig.me via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyAmazon(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder()
                .proxy(proxy)
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()

            val request = Request.Builder()
                .url("https://checkip.amazonaws.com")
                .header("User-Agent", "curl/7.64.1")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val ip = response.body?.string()?.trim() ?: ""
                    if (ip.isNotEmpty()) {
                        LogRepository.i("IP lookup via Amazon completed", "IpWhois")
                        IpInfo(ip, "Unknown", "", getFlagEmoji(""), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("Amazon IP lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyIpinfoIo(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder()
                .proxy(proxy)
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()

            val request = Request.Builder()
                .url("https://ipinfo.io/json")
                .header("User-Agent", "Mozilla/5.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country"]?.jsonPrimitive?.content ?: ""

                    if (ip.isNotEmpty()) {
                        LogRepository.i("IP lookup via ipinfo.io completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("ipinfo.io via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryDirectIpSb(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder()
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val request = Request.Builder().url("https://api.ip.sb/geoip").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) {
                        val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                        val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryDirectIpify(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder()
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val request = Request.Builder().url("https://api.ipify.org?format=json").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) IpInfo(ip, "Unknown", "", getFlagEmoji(""), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryDirectIpinfoIo(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder()
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val request = Request.Builder().url("https://ipinfo.io/json").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryDirectIfconfig(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder()
                .connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val request = Request.Builder().url("https://ifconfig.me/all.json").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip_addr"]?.jsonPrimitive?.content ?: ""
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) IpInfo(ip, "Unknown", countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryViaProxyIpWhoIs(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder().proxy(proxy).connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://ipwho.is/").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) {
                        LogRepository.i("Geo-data lookup via ipwho.is completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("ipwho.is via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyFreeIpApi(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder().proxy(proxy).connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://freeipapi.com/api/json").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ipAddress"]?.jsonPrimitive?.content ?: ""
                    val countryCode = root["countryCode"]?.jsonPrimitive?.content ?: ""
                    val country = root["countryName"]?.jsonPrimitive?.content ?: "Unknown"
                    if (ip.isNotEmpty()) {
                        LogRepository.i("Geo-data lookup via freeipapi completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("freeipapi via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryDirectIpWhoIs(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder().connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://ipwho.is/").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryDirectFreeIpApi(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder().connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://freeipapi.com/api/json").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ipAddress"]?.jsonPrimitive?.content ?: ""
                    val countryCode = root["countryCode"]?.jsonPrimitive?.content ?: ""
                    val country = root["countryName"]?.jsonPrimitive?.content ?: "Unknown"
                    if (ip.isNotEmpty()) IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryViaProxyGeojs(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder().proxy(proxy).connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://get.geojs.io/v1/ip/geo.json").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) {
                        LogRepository.i("Geo-data lookup via geojs.io completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("geojs.io via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyReallyFree(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder().proxy(proxy).connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://reallyfreegeoip.org/json/").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country_name"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) {
                        LogRepository.i("Geo-data lookup via reallyfreegeoip completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("reallyfreegeoip via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyGeoIpLookup(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder().proxy(proxy).connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://json.geoiplookup.io/").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country_name"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) {
                        LogRepository.i("Geo-data lookup via geoiplookup.io completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("geoiplookup.io via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryViaProxyFreeFreeIpApi(socksHost: String, socksPort: Int): IpInfo? {
        return try {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(socksHost, socksPort))
            val client = NetworkClient.instance.newBuilder().proxy(proxy).connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://free.freeipapi.com/api/json").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ipAddress"]?.jsonPrimitive?.content ?: ""
                    val countryCode = root["countryCode"]?.jsonPrimitive?.content ?: ""
                    val country = root["countryName"]?.jsonPrimitive?.content ?: "Unknown"
                    if (ip.isNotEmpty()) {
                        LogRepository.i("Geo-data lookup via free.freeipapi completed ($country)", "IpWhois")
                        IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false)
                    } else null
                } else null
            }
        } catch (e: Throwable) {
            LogRepository.w("free.freeipapi via SOCKS lookup failed", "IpWhois")
            null
        }
    }

    private fun tryDirectGeojs(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder().connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://get.geojs.io/v1/ip/geo.json").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryDirectReallyFree(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder().connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://reallyfreegeoip.org/json/").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country_name"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryDirectGeoIpLookup(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder().connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://json.geoiplookup.io/").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ip"]?.jsonPrimitive?.content ?: ""
                    val country = root["country_name"]?.jsonPrimitive?.content ?: "Unknown"
                    val countryCode = root["country_code"]?.jsonPrimitive?.content ?: ""
                    if (ip.isNotEmpty()) IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    private fun tryDirectFreeFreeIpApi(): IpInfo? {
        return try {
            val client = NetworkClient.instance.newBuilder().connectTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(4000, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            val request = Request.Builder().url("https://free.freeipapi.com/api/json").header("User-Agent", "Mozilla/5.0").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string() ?: return null
                    val root = json.parseToJsonElement(jsonStr).jsonObject
                    val ip = root["ipAddress"]?.jsonPrimitive?.content ?: ""
                    val countryCode = root["countryCode"]?.jsonPrimitive?.content ?: ""
                    val country = root["countryName"]?.jsonPrimitive?.content ?: "Unknown"
                    if (ip.isNotEmpty()) IpInfo(ip, country, countryCode, getFlagEmoji(countryCode), false) else null
                } else null
            }
        } catch (_: Throwable) { null }
    }

    fun reset() {
        synchronized(this) {
            stateGeneration++
            exitCacheGeneration++
            visibleLookupKey = null
            lastTunnelOkKey = null
            lastTunnelOkAt = 0L
            exitCache = null
            _ipInfo.value = IpInfo()
        }
    }

    private fun String.toEndpointHost(): String = trim().removeSurrounding("[", "]").lowercase()

    private fun getFlagEmoji(countryCode: String): String {
        if (countryCode.length != 2) return "\uD83C\uDF10"
        val firstLetter = countryCode[0].uppercaseChar().code - 'A'.code + 0x1F1E6
        val secondLetter = countryCode[1].uppercaseChar().code - 'A'.code + 0x1F1E6
        return codePointToString(firstLetter) + codePointToString(secondLetter)
    }

    private fun codePointToString(codePoint: Int): String {
        return if (codePoint <= 0xFFFF) {
            codePoint.toChar().toString()
        } else {
            val high = ((codePoint - 0x10000) shr 10) + 0xD800
            val low = ((codePoint - 0x10000) and 0x3FF) + 0xDC00
            high.toChar().toString() + low.toChar().toString()
        }
    }
}
