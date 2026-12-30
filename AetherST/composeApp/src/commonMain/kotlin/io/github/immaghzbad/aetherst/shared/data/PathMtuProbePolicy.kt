package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.MtuProbeResult
import io.github.immaghzbad.aetherst.shared.model.ProbeStatus

/** Keeps repeat-confirmed current-route packet evidence separate from a tunnel MTU recommendation. */
internal object PathMtuProbePolicy {
    const val MINIMUM_PROBE_MTU = 1200
    private const val REQUIRED_CONFIRMATIONS = 2

    fun result(
        oversizedProbeReceived: Boolean,
        baselineProbeReceived: Boolean,
        confirmedPathMtu: Int?,
        confirmationSuccesses: Int,
    ): MtuProbeResult {
        if (oversizedProbeReceived) {
            // This endpoint/platform did not establish a usable DF boundary (for example, DF may be ignored).
            return MtuProbeResult(status = ProbeStatus.SKIPPED)
        }
        if (!baselineProbeReceived || confirmedPathMtu == null || confirmationSuccesses < REQUIRED_CONFIRMATIONS) {
            return MtuProbeResult(status = ProbeStatus.FAILED)
        }

        // This probe does not identify whether the current route is tunneled or which encapsulation is in use.
        // Retain only the confirmed packet-size lower bound; never infer a TUN MTU from a guessed overhead.
        return MtuProbeResult(
            status = ProbeStatus.SUCCESS,
            rawPathMtu = confirmedPathMtu,
            tunnelVerified = false,
        )
    }
}
