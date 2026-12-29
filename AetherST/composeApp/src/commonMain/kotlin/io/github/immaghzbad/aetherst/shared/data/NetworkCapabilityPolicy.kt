package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.NetworkCapability
import java.util.concurrent.CancellationException

/** Keeps failed reachability probes from being reported as either positive or negative capability evidence. */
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

    fun dpiResponse(statusCode: Int): NetworkCapability = when (statusCode) {
        204 -> NetworkCapability.UNSUPPORTED
        403, 407 -> NetworkCapability.SUPPORTED
        else -> NetworkCapability.UNKNOWN
    }

    fun networkType(dpiEvidence: NetworkCapability): String = when (dpiEvidence) {
        NetworkCapability.SUPPORTED -> "restricted"
        NetworkCapability.UNSUPPORTED -> "open"
        NetworkCapability.UNKNOWN -> "unknown"
    }
}
