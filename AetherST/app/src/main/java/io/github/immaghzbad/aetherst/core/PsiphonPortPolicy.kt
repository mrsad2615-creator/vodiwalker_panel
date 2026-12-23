package io.github.immaghzbad.aetherst.core

/** Pure port-selection/retry policy so listener collision behavior can be tested without the native SDK. */
internal object PsiphonPortPolicy {
    const val DEFAULT_SOCKS_PORT = 3_080

    fun requestedSocksPort(configuredPort: String, socksPort: String, httpPort: String): Int {
        val requested = configuredPort.toIntOrNull()?.takeIf { it in 0..65_535 } ?: DEFAULT_SOCKS_PORT
        // Psiphon uses port zero for an atomic OS allocation. Preserve an explicit zero and use it when its
        // configured listener would collide with one of this app's local proxy ports.
        if (requested == 0) return 0

        val socks = socksPort.toIntOrNull() ?: 1_819
        val http = httpPort.toIntOrNull() ?: 1_820
        val reserved = setOf(socks, http, socks + 1, socks + 2, http + 1, http + 2)
        return if (requested in reserved) 0 else requested
    }

    /** Avoid requesting a fixed listener port that another local process already owns. */
    fun selectAvailableSocksPort(requestedPort: Int, requestedPortBindable: Boolean): Int =
        if (requestedPort in 1..65_535 && !requestedPortBindable) 0 else requestedPort

    /** Return the automatic-port retry only when a fixed-port attempt failed before a usable listener appeared. */
    fun automaticRetryPort(requestedPort: Int, listenerReady: Boolean, retryAllowed: Boolean): Int? =
        0.takeIf { retryAllowed && requestedPort in 1..65_535 && !listenerReady }
}
