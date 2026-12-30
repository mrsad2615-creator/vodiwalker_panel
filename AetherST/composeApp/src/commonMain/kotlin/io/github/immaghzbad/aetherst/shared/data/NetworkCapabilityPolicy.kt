package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.NetworkCapability
import java.util.concurrent.CancellationException

/**
 * Only positive reachability proves support; a missed endpoint is unknown,
 * while an explicit platform limitation is unsupported.
 */
internal object NetworkCapabilityPolicy {
    fun probe(check: () -> Boolean): NetworkCapability = try {
        if (check()) NetworkCapability.SUPPORTED else NetworkCapability.UNKNOWN
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: UnsupportedOperationException) {
        NetworkCapability.UNSUPPORTED
    } catch (_: Exception) {
        NetworkCapability.UNKNOWN
    }

    fun combine(observations: Iterable<NetworkCapability>): NetworkCapability = when {
        observations.any { it == NetworkCapability.SUPPORTED } -> NetworkCapability.SUPPORTED
        observations.any { it == NetworkCapability.UNSUPPORTED } -> NetworkCapability.UNSUPPORTED
        else -> NetworkCapability.UNKNOWN
    }

    /** Generic Internet/HTTPS reachability is not protocol-specific evidence of DPI. */
    fun unverifiedDpiEvidence(): NetworkCapability = NetworkCapability.UNKNOWN

    fun networkType(dpiEvidence: NetworkCapability): String = when (dpiEvidence) {
        NetworkCapability.SUPPORTED -> "restricted"
        NetworkCapability.UNSUPPORTED -> "open"
        NetworkCapability.UNKNOWN -> "unknown"
    }
}
