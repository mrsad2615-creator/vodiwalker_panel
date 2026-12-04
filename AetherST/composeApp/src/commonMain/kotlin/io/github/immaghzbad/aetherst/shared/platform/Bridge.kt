package io.github.immaghzbad.aetherst.shared.platform

import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.FastestResult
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
    /** Wall-clock length of the last successful connect, shown as a "connected in" badge. */
    val connectDurationMs = MutableStateFlow<Long?>(null)
    /** True when the last connect adopted a pre-warmed core. */
    val connectInstant = MutableStateFlow(false)
    /** True while the session runs on the Psiphon last-resort fallback (the direct link could not come up). */
    val lastResortActive = MutableStateFlow(false)
    /** True while the session runs as the two-layer link: Cloudflare tunnel riding inside Psiphon. */
    val dualLayerActive = MutableStateFlow(false)
    /** Progress of a two-layer connect, shown while connecting: 0 none, 1 Psiphon road, 2 Cloudflare tunnel through it. */
    val dualLayerPhase = MutableStateFlow(0)
    /** Flagship/strong mode measurement of the live link (exit country, ping, speed); null until measured. */
    val fastestResult = MutableStateFlow<FastestResult?>(null)
    /** True while that measurement runs (the dashboard says "measuring…" instead of a stale number). */
    val fastestMeasuring = MutableStateFlow(false)

    var pickFile: ((onResult: (String?) -> Unit) -> Unit)? = null
    var saveFile: ((fileName: String, content: String, onResult: (Boolean) -> Unit) -> Unit)? = null
}
