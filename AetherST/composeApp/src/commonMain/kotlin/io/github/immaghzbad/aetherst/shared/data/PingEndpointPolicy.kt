package io.github.immaghzbad.aetherst.shared.data

/** Selects the SOCKS endpoint that represents the route currently carrying the user's session. */
object PingEndpointPolicy {
    data class Endpoint(val host: String, val port: Int)

    /**
     * A selected proxy chain is fail-closed for this probe too: if its local listener is not confirmed,
     * do not silently report the latency of the direct underlay as the user's active-route ping.
     */
    fun select(
        torActive: Boolean,
        torProxyUrl: String?,
        psiphonActive: Boolean,
        psiphonProxyUrl: String?,
        sessionSocksHost: String?,
        sessionSocksPort: Int?,
        configuredSocksHost: String,
        configuredSocksPort: Int,
    ): Endpoint? {
        if (torActive) return parseSocksProxyUrl(torProxyUrl)
        if (psiphonActive) return parseSocksProxyUrl(psiphonProxyUrl)

        val sessionPort = sessionSocksPort?.takeIf { it in VALID_PORTS }
        val port = sessionPort ?: configuredSocksPort.takeIf { it in VALID_PORTS } ?: return null
        val host = (if (sessionPort != null) {
            sessionSocksHost?.trim()?.takeIf { it.isNotEmpty() } ?: configuredSocksHost.trim()
        } else {
            configuredSocksHost.trim()
        }).ifEmpty { LOOPBACK }
        return Endpoint(host, port)
    }

    /** Parse only unauthenticated SOCKS URLs supported by java.net.Proxy; reject malformed or credentialed URLs. */
    fun parseSocksProxyUrl(proxyUrl: String?): Endpoint? {
        val value = proxyUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val schemeEnd = value.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = value.substring(0, schemeEnd).lowercase()
        if (scheme != "socks5" && scheme != "socks") return null

        val authority = value.substring(schemeEnd + 3)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (authority.isEmpty() || '@' in authority || authority.any { it.isWhitespace() }) return null

        val host: String
        val portText: String
        if (authority.startsWith('[')) {
            val closeBracket = authority.indexOf(']')
            if (closeBracket <= 1 || authority.getOrNull(closeBracket + 1) != ':') return null
            host = authority.substring(1, closeBracket)
            portText = authority.substring(closeBracket + 2)
        } else {
            val colon = authority.lastIndexOf(':')
            if (colon <= 0 || authority.indexOf(':') != colon) return null
            host = authority.substring(0, colon)
            portText = authority.substring(colon + 1)
        }

        val port = portText.toIntOrNull()?.takeIf { it in VALID_PORTS } ?: return null
        if (host.isBlank()) return null
        return Endpoint(host, port)
    }

    private val VALID_PORTS = 1..65_535
    private const val LOOPBACK = "127.0.0.1"
}
