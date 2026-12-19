package io.github.immaghzbad.aetherst.shared.platform

import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.FastestResult
import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind
import io.github.immaghzbad.aetherst.shared.model.ScoutState
import io.github.immaghzbad.aetherst.shared.model.SessionTraffic
import kotlinx.coroutines.flow.MutableStateFlow

interface BridgeContract {
    val statusOverride: MutableStateFlow<ConnectionStatus?>
    val trafficOverride: MutableStateFlow<SessionTraffic?>
    val elapsedOverride: MutableStateFlow<Long?>
    val isWaitingForCode: MutableStateFlow<Boolean?>
}

object Bridge : BridgeContract {
    var submitLoginCode: ((String) -> Unit)? = null

    @Volatile
    var mimGuardActive: Boolean = false

    override val statusOverride = MutableStateFlow<ConnectionStatus?>(null)
    override val trafficOverride = MutableStateFlow<SessionTraffic?>(null)
    override val elapsedOverride = MutableStateFlow<Long?>(null)
    override val isWaitingForCode = MutableStateFlow<Boolean?>(null)
    /** Live state of the "best & strongest connection" scout (Android engine writes, the UI reads). */
    val scoutState = MutableStateFlow<ScoutState?>(null)
    /** What the app is doing about the link right now (searching after a fade, bridged over Psiphon directly, a new link) — the VPN notification and the status line read it. */
    val linkNotice = MutableStateFlow(LinkNotice(LinkNoticeKind.NONE))
    /** Seconds until the scout's next background check — updated once a second on its own, so the countdown tick
     *  re-composes one small leaf of the scout card and not the card (or anything above it). */
    val scoutCountdown = MutableStateFlow(0)
    /** Wall-clock length of the last successful connect, shown as a "connected in" badge. */
    val connectDurationMs = MutableStateFlow<Long?>(null)
    /** True when the last connect adopted a pre-warmed core. */
    val connectInstant = MutableStateFlow(false)
    /** True while the session runs on the Psiphon last-resort fallback (the direct link could not come up). */
    val lastResortActive = MutableStateFlow(false)
    /** True while the session runs as the two-layer link: Cloudflare tunnel riding inside Psiphon. */
    val dualLayerActive = MutableStateFlow(false)
    /** True while the Psiphon chain is up but stepped back to the side road (it was clearly slower than the direct link); the direct link carries the session meanwhile. */
    val chainStandby = MutableStateFlow(false)
    /** True while Psiphon itself reports a tunnel up and its SDK-reported SOCKS listener is usable. */
    val psiphonConnected = MutableStateFlow(false)
    /** Actual loopback SOCKS port selected by Psiphon; null until its listener callback confirms a port. */
    val psiphonProxyPort = MutableStateFlow<Int?>(null)
    /** Local SOCKS endpoint for the active core (or its mux), not merely the user's configured port. */
    val sessionSocksHost = MutableStateFlow<String?>(null)
    val sessionSocksPort = MutableStateFlow<Int?>(null)
    /** True while Psiphon runs as a side road: only the destinations the core keeps refusing go over it. */
    val rescueChainActive = MutableStateFlow(false)
    /** Progress of a two-layer connect, shown while connecting: 0 none, 1 Psiphon road, 2 Cloudflare tunnel through it. */
    val dualLayerPhase = MutableStateFlow(0)
    /** Flagship/strong mode measurement of the live link (exit country, ping, speed); null until measured. */
    val fastestResult = MutableStateFlow<FastestResult?>(null)
    /** True while that measurement runs (the dashboard says "measuring…" instead of a stale number). */
    val fastestMeasuring = MutableStateFlow(false)
    /**
     * Written by the VPN service: true only while the TUN interface and its engine are live; "connected" in the UI
     * (TUNNEL mode) needs this. The default is true — the signal means "the service reports the TUN gone"
     * (revoked, destroyed, rolled back), never "nobody has told us yet": a service instance clears it on creation
     * and sets it again once the interface is up.
     */
    val tunActive = MutableStateFlow(true)
    /** True for a session that was connected in turbo mode (connect first, optimise later). */
    val turboSession = MutableStateFlow(false)
    /** Smart chain egress released the Psiphon chain for this session; the value is how many times slower it was (0 = not released). */
    val chainAutoReleasedRatio = MutableStateFlow(0f)

    var pickFile: ((onResult: (String?) -> Unit) -> Unit)? = null
    var saveFile: ((fileName: String, content: String, onResult: (Boolean) -> Unit) -> Unit)? = null
}
