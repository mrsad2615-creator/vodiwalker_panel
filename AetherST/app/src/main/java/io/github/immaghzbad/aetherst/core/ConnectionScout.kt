package io.github.immaghzbad.aetherst.core

import android.content.Context
import android.net.ConnectivityManager
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import io.github.immaghzbad.aetherst.shared.model.AetherScanMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import io.github.immaghzbad.aetherst.shared.model.ScoutPhase
import io.github.immaghzbad.aetherst.shared.model.ScoutState
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import kotlin.random.Random

/**
 * "Best & strongest connection" — the link scout.
 *
 * Phase 1, BEFORE the tunnel connects ([searchBeforeConnect], run inside the connect so the
 * user watches the search): up to [PRE_BUDGET_MS] is spent racing Cloudflare edges and
 * transports. Every candidate is a real core started on its own port pinned to one edge,
 * measured through its SOCKS listener (median latency of three requests, request failures,
 * a short download) and stopped again; three run at a time. The strongest measured link is
 * handed back and the controller brings the tunnel up on it. When nothing answers the
 * controller does a normal (scanning) connect.
 *
 * Phase 2, AFTER the connect ([startWatching]): every few minutes the live link and the best
 * alternatives are re-measured; a link that is clearly stronger (twice in a row, or
 * dramatically once) replaces the live one through the [Host] without dropping the tunnel.
 *
 * The last winner is remembered for [BEST_TTL_MS] and seeded first into the next search.
 */
class ConnectionScout(private val context: Context, private val host: Host) {

    interface Host {
        /** Port the tunnel engine dials (the user-facing SOCKS port). */
        fun userPort(): Int

        /** Configuration the running core was started with. */
        fun sessionConfig(): AetherConfig

        /** Moves the tunnel onto [candidate] without dropping it; false when it had to roll back. */
        suspend fun switchTo(candidate: ScoutCandidate): Boolean

        /** True while the connect attempt or the running session is still alive. */
        fun sessionLive(): Boolean
    }

    /** Outcome of the pre-connect search: the strongest measured link plus every measurement. */
    data class SearchResult(
        val winner: ScoutCandidate?,
        val results: List<ScoutCandidate>,
        val tested: Int,
        val durationMs: Long,
    )

    private data class Slot(val protocol: String, val transport: String, val port: Int, val label: String, val pinned: Boolean = true)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile
    private var running = false

    val isRunning: Boolean get() = running

    // ------------------------------------------------------------------ phase 1: search before the connect

    /**
     * Measures the candidates with throw-away cores and returns the strongest one. Runs inside
     * the caller's connect coroutine (so cancelling the connect cancels the search) and never
     * spends more than about [PRE_BUDGET_MS].
     */
    /** [budgetMs] is shorter when the Psiphon chain is on, so the chain still fits in the same minute. */
    suspend fun searchBeforeConnect(config: AetherConfig, seed: ScoutCandidate? = null, budgetMs: Long = PRE_BUDGET_MS): SearchResult {
        val started = System.currentTimeMillis()
        val deadline = started + budgetMs
        val bytes = downloadBytes()
        val base = host.sessionConfig()
        val userPort = host.userPort()
        val ports = probePorts(userPort)
        val candidates = buildCandidates(base, seed)
        val total = candidates.size
        val measured = ArrayList<ScoutCandidate>(total)
        var tested = 0

        publish(ScoutState(phase = ScoutPhase.SEARCHING, progress = 0f, tested = 0, total = total, candidates = emptyList()))
        for (batch in candidates.chunked(PARALLEL)) {
            if (!host.sessionLive() || System.currentTimeMillis() > deadline) break
            // Never let the last batch run past the budget by more than a few seconds.
            val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(MIN_PROBE_TIMEOUT_MS)
            val batchTimeout = min(PROBE_TIMEOUT_MS, remaining)
            val batchResults = coroutineScope {
                batch.mapIndexed { i, c ->
                    async { probeCandidate(base, c, ports[i], bytes, if (c.endpoint == AUTO_ENDPOINT) min(AUTO_PROBE_TIMEOUT_MS, remaining) else batchTimeout) }
                }.awaitAll()
            }
            measured += batchResults
            tested += batch.size
            publish(
                ScoutState(
                    phase = ScoutPhase.SEARCHING,
                    progress = (tested.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    tested = tested,
                    total = total,
                    candidates = measured.toList(),
                ),
            )
            // Faster connect: a link that is already strong ends the search instead of measuring every edge.
            val bestSoFar = measured.filter { it.ok }.maxByOrNull { it.score }
            if (bestSoFar != null && bestSoFar.score >= STRONG_LINK_SCORE) {
                LogRepository.i(
                    "[Scout] strong link found after $tested of $total probes (${bestSoFar.label} ${bestSoFar.endpoint}, " +
                        "latency=${bestSoFar.latencyMs}ms kbps=${bestSoFar.kbps} score=${(bestSoFar.score * 100).toInt()}%) -> connecting now",
                )
                break
            }
        }

        val ranked = measured.filter { it.ok }.sortedByDescending { it.score }
        val winner = ranked.firstOrNull()
        val duration = System.currentTimeMillis() - started
        LogRepository.i(
            "[Scout] pre-connect search finished in ${duration / 1000}s: tested=$tested ok=${ranked.size}" +
                (winner?.let { " -> ${it.label} ${it.endpoint} latency=${it.latencyMs}ms kbps=${it.kbps}" } ?: " -> nothing answered"),
        )
        publish(
            ScoutState(
                // Nothing answered: there is no link to lock, so the card must not claim one (the plain connect follows).
                phase = if (winner != null) ScoutPhase.LOCKED else ScoutPhase.IDLE,
                progress = 1f,
                tested = tested,
                total = total,
                candidates = measured.toList(),
                best = winner,
                activeLink = winner?.copy(isCurrent = true),
                lastDurationMs = duration,
            ),
        )
        return SearchResult(winner, measured.toList(), tested, duration)
    }

    // ------------------------------------------------------------------ phase 2: watch after the connect

    /** Starts the background re-checks for a tunnel that is up (on [SearchResult.winner] or on the normal link). */
    fun startWatching(config: AetherConfig, initial: SearchResult) {
        job?.cancel()
        running = true
        job = scope.launch {
            try {
                watch(config, initial)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Scout] watch pass aborted: ${e.localizedMessage}")
                publish((Bridge.scoutState.value ?: ScoutState()).copy(phase = ScoutPhase.KEEPING, nextCheckInSeconds = 0))
            }
        }
    }

    fun stop() {
        running = false
        job?.cancel()
        job = null
        Bridge.scoutState.value = ScoutState(phase = ScoutPhase.IDLE)
    }

    private suspend fun watch(config: AetherConfig, initial: SearchResult) {
        val intervalSec = config.bestConnectionIntervalMin.coerceIn(3, 30) * 60
        val bytes = downloadBytes()
        val userPort = host.userPort()
        val ports = probePorts(userPort)

        var switches = 0
        var results = initial.results
        val tested = initial.tested
        val total = initial.results.size.coerceAtLeast(1)
        var best = initial.winner
        var active = initial.winner?.copy(isCurrent = true)
        var current = active
        var pendingWinner: ScoutCandidate? = null

        fun state(phase: ScoutPhase, nextCheck: Int, switchingTo: ScoutCandidate? = null) = ScoutState(
            phase = phase,
            progress = 1f,
            tested = tested,
            total = total,
            candidates = results,
            current = current,
            best = switchingTo ?: best,
            activeLink = active,
            nextCheckInSeconds = nextCheck,
            switches = switches,
            lastDurationMs = initial.durationMs,
        )

        publish(state(ScoutPhase.KEEPING, intervalSec))

        // ---- background watch: every few minutes re-measure the current link and the top alternatives
        while (running && host.sessionLive()) {
            var left = intervalSec
            while (left > 0 && running && host.sessionLive()) {
                publish(state(ScoutPhase.KEEPING, left))
                delay(1_000)
                left -= 1
            }
            if (!running || !host.sessionLive()) break

            val cfg = host.sessionConfig()
            val now = measureCurrent(cfg, userPort, bytes, active).copy(isCurrent = true)
            current = now
            val activeNow = active?.copy(latencyMs = now.latencyMs, kbps = now.kbps, score = now.score, ok = now.ok, isCurrent = true) ?: now
            active = activeNow
            val alternatives = results.filter { it.ok && !it.isCurrent && it.endpoint != activeNow.endpoint }.sortedByDescending { it.score }.take(RECHECK_TOP)
            val rechecked = if (alternatives.isEmpty()) emptyList() else coroutineScope {
                alternatives.mapIndexed { i, c -> async { probeCandidate(cfg, c, ports[i % ports.size], bytes, PROBE_TIMEOUT_MS) } }.awaitAll()
            }
            results = mergeResults(results, rechecked)
            val win = pickWinner(rechecked.filter { it.ok }.sortedByDescending { it.score }, active)
            if (win == null) {
                pendingWinner = null
                publish(state(ScoutPhase.KEEPING, intervalSec))
                continue
            }
            val dramatic = win.score > activeNow.score * 1.6f + 0.1f
            val confirmed = pendingWinner != null && pendingWinner.endpoint == win.endpoint && pendingWinner.protocol == win.protocol
            if (!dramatic && !confirmed) {
                pendingWinner = win
                LogRepository.i("[Scout] ${win.label} ${win.endpoint} leads once (${win.score} vs ${activeNow.score}); waiting for a second win before switching")
                publish(state(ScoutPhase.KEEPING, intervalSec))
                continue
            }
            pendingWinner = null
            publish(state(ScoutPhase.SWITCHING, 0, switchingTo = win))
            val ok = try {
                host.switchTo(win)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Scout] switch error: ${e.localizedMessage}")
                false
            }
            if (ok) {
                switches += 1
                active = win.copy(isCurrent = true)
                current = active
                best = win
                persistBest(win)
                LogRepository.i("[Scout] background check moved the tunnel to ${win.label} ${win.endpoint} (latency=${win.latencyMs}ms kbps=${win.kbps})")
            } else {
                LogRepository.w("[Scout] background switch to ${win.endpoint} failed -> keeping the current link")
            }
            publish(state(ScoutPhase.KEEPING, intervalSec))
        }
    }

    // ------------------------------------------------------------------ measuring

    /** The link the tunnel is on right now, measured through the user-facing port. */
    private suspend fun measureCurrent(base: AetherConfig, port: Int, bytes: Int, known: ScoutCandidate?): ScoutCandidate {
        val label = known?.label ?: protocolLabel(base)
        val proto = known?.protocol ?: base.protocol.name.lowercase()
        val transport = known?.transport ?: if (base.protocol == AetherProtocol.MASQUE && base.h2Mode) "h2" else if (base.protocol == AetherProtocol.MASQUE) "h3" else "udp"
        val endpoint = known?.endpoint ?: "—"
        val r = LinkProbe.measure(port, bytes, "current $label")
        return ScoutCandidate(
            label = label,
            endpoint = endpoint,
            protocol = proto,
            transport = transport,
            latencyMs = r.latencyMs,
            kbps = r.kbps,
            score = if (r.ok) LinkProbe.score(r.latencyMs, r.kbps, r.failures) else 0f,
            ok = r.ok,
            isCurrent = true,
        )
    }

    /** Starts a throw-away core on [port] pinned to the candidate's edge, measures it, stops it. */
    private suspend fun probeCandidate(base: AetherConfig, cand: ScoutCandidate, port: Int, bytes: Int, timeoutMs: Long = PROBE_TIMEOUT_MS): ScoutCandidate {
        val probe = AetherProcessRunner(context)
        try {
            val cfg = probeConfig(base, cand)
            // Through the Psiphon road every handshake costs a few more round trips: wait longer for the port.
            val waitPortMs = if (cfg.upstreamProxyEnabled) PORT_WAIT_ROAD_MS else PORT_WAIT_MS
            val outcome = withTimeoutOrNull(timeoutMs) {
                probe.start(cfg, "127.0.0.1:$port", onCodeRequired = {}, inputProvider = { "" })
                val waitUntil = System.currentTimeMillis() + waitPortMs
                var ready = false
                while (System.currentTimeMillis() < waitUntil) {
                    val st = probe.connectionStatus.value
                    if (st == ConnectionStatus.ERROR) return@withTimeoutOrNull null
                    if (st == ConnectionStatus.SOCKS_READY || LinkProbe.portOpen(port)) {
                        ready = true
                        break
                    }
                    delay(150)
                }
                if (!ready) return@withTimeoutOrNull null
                delay(250)
                LinkProbe.measure(port, bytes, "${cand.label} ${cand.endpoint}")
            }
            val r = outcome ?: return cand.copy(ok = false, latencyMs = -1, kbps = -1, score = 0f)
            if (!r.ok) return cand.copy(ok = false, latencyMs = -1, kbps = -1, score = 0f)
            return cand.copy(ok = true, latencyMs = r.latencyMs, kbps = r.kbps, score = LinkProbe.score(r.latencyMs, r.kbps, r.failures))
        } finally {
            runCatching { probe.release() }
        }
    }

    private fun probeConfig(base: AetherConfig, cand: ScoutCandidate): AetherConfig {
        val proto = runCatching { AetherProtocol.valueOf(cand.protocol.uppercase()) }.getOrDefault(base.protocol)
        // A pinned edge dials one gateway; "auto" lets the core scan its own (GOOL inside the two-layer link).
        val pinned = cand.endpoint.contains(":")
        // Two-layer link: keep the road (Psiphon SOCKS) from the session so the probe measures the real path.
        val road = base.upstreamProxyEnabled && base.upstreamProxy.isNotBlank()
        return base.copy(
            protocol = proto,
            h2Mode = cand.transport == "h2",
            peer = if (pinned) cand.endpoint else "",
            wgPeer = if (pinned && proto == AetherProtocol.WG) cand.endpoint else "",
            wiwOuter = "",
            wiwInner = "",
            wiwScan = false,
            quickReconnect = false,
            smartReconnect = false,
            reconnectRetryLimit = 1,
            noDataCheck = true,
            validateSecs = 4,
            reconnectSecs = 1,
            echEnabled = false,
            httpProxyEnabled = false,
            cloakEnabled = false,
            mimEnabled = false,
            psiphonEnabled = false,
            torEnabled = false,
            upstreamProxyEnabled = road,
            upstreamProxy = if (road) base.upstreamProxy else "",
            shareHotspot = false,
            firewallMark = "",
            bestConnectionEnabled = false,
            instantConnect = false,
            scanMode = AetherScanMode.TURBO,
        )
    }

    // ------------------------------------------------------------------ candidates

    /**
     * WireGuard gets the biggest share (it carries the flagship profile): eight edges spread
     * over the WARP port range, plus MASQUE on 443 as alternatives. The remembered best link,
     * when fresh, is measured first.
     */
    private fun buildCandidates(base: AetherConfig, seed: ScoutCandidate?): List<ScoutCandidate> {
        val ips = EDGE_IPS.shuffled(Random(System.nanoTime()))
        // Only the user's own protocol is measured, so a win never rewrites the protocol they chose (a WireGuard
        // user used to be switched to MASQUE when a MASQUE edge measured better). The carrier may differ within a
        // protocol (MASQUE H3 vs H2, GOOL H3 vs H2); WireGuard is UDP only. Through a SOCKS road only TCP fits.
        val road = base.upstreamProxyEnabled && base.upstreamProxy.isNotBlank()
        val groups: List<List<Slot>> = when (base.protocol) {
            AetherProtocol.WG -> listOf(wgSlots(MAX_CANDIDATES))
            AetherProtocol.GOOL -> if (road) listOf(
                slots("gool", "h2", 443, "GOOL H2", MAX_CANDIDATES),
            ) else listOf(
                slots("gool", "h3", 443, "GOOL H3", 8),
                slots("gool", "h2", 443, "GOOL H2", 4),
            )
            AetherProtocol.MASQUE -> if (road) listOf(
                slots("masque", "h2", 443, "MASQUE H2", MAX_CANDIDATES),
            ) else if (base.h2Mode) listOf(
                slots("masque", "h2", 443, "MASQUE H2", 8),
                slots("masque", "h3", 443, "MASQUE H3", 4),
            ) else listOf(
                slots("masque", "h3", 443, "MASQUE H3", 8),
                slots("masque", "h2", 443, "MASQUE H2", 4),
            )
            else -> emptyList()
        }
        val fresh = interleave(groups).take(MAX_CANDIDATES).mapIndexed { i, slot ->
            ScoutCandidate(
                label = slot.label,
                endpoint = if (slot.pinned) "${ips[i % ips.size]}:${slot.port}" else AUTO_ENDPOINT,
                protocol = slot.protocol,
                transport = slot.transport,
            )
        }
        val s = seed ?: return fresh
        if (!s.endpoint.contains(":") && s.endpoint != AUTO_ENDPOINT) return fresh
        // A remembered link of another protocol (from before the per-protocol search) is not a candidate here.
        if (s.protocol.lowercase() != base.protocol.name.lowercase()) return fresh
        return listOf(s.copy(ok = false, latencyMs = -1, kbps = -1, score = 0f, isCurrent = false)) +
            fresh.filter { it.endpoint != s.endpoint }.take(MAX_CANDIDATES - 1)
    }

    /** WireGuard edges over the ports WARP answers on; 2408 first because it is the most widely open. */
    private fun wgSlots(n: Int): List<Slot> = List(n) { i -> Slot("wg", "udp", WG_PORTS[i % WG_PORTS.size], "WireGuard") }

    private fun slots(protocol: String, transport: String, port: Int, label: String, n: Int): List<Slot> =
        List(n) { Slot(protocol, transport, port, label) }

    private fun <T> interleave(groups: List<List<T>>): List<T> {
        val out = ArrayList<T>()
        val max = groups.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) {
            for (g in groups) {
                if (i < g.size) out.add(g[i])
            }
        }
        return out
    }

    /** A candidate wins only when it is clearly stronger than the link in use. */
    private fun pickWinner(ranked: List<ScoutCandidate>, current: ScoutCandidate?): ScoutCandidate? {
        val best = ranked.firstOrNull() ?: return null
        val currentOk = current != null && current.ok
        if (!currentOk) return best
        val curScore = current!!.score
        return if (best.score > curScore * SWITCH_MARGIN + 0.03f) best else null
    }

    private fun mergeResults(old: List<ScoutCandidate>, fresh: List<ScoutCandidate>): List<ScoutCandidate> {
        val key = { c: ScoutCandidate -> "${c.protocol}|${c.endpoint}" }
        val freshKeys = fresh.map(key).toSet()
        return old.filter { key(it) !in freshKeys } + fresh
    }

    private fun protocolLabel(cfg: AetherConfig): String = when (cfg.protocol) {
        AetherProtocol.MASQUE -> if (cfg.h2Mode) "MASQUE H2" else "MASQUE H3"
        AetherProtocol.WG -> "WireGuard"
        AetherProtocol.GOOL -> "GOOL"
        else -> cfg.protocol.displayName
    }

    private fun probePorts(userPort: Int): List<Int> = listOf(userPort + 10, userPort + 11, userPort + 12)

    /** Light profile: ~300 KB per candidate on mobile data, ~1 MB on Wi-Fi. */
    private fun downloadBytes(): Int = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (cm.isActiveNetworkMetered) 300_000 else 1_000_000
    } catch (_: Exception) {
        300_000
    }

    private fun publish(state: ScoutState) {
        Bridge.scoutState.value = state
    }

    private fun persistBest(c: ScoutCandidate) {
        rememberBest(context, c, if (twoLayerSession) KEY_BEST_2L else KEY_BEST)
    }

    /** True while the session's cores dial through a road (Psiphon), i.e. the two-layer link. */
    private val twoLayerSession: Boolean
        get() = runCatching { host.sessionConfig().upstreamProxyEnabled }.getOrDefault(false)

    data class SavedBest(val protocol: String, val endpoint: String, val transport: String, val label: String)

    companion object {
        const val KEY_BEST = "scout_last_best"
        /** Remembered best link of the two-layer session (kept apart from the single-layer one). */
        const val KEY_BEST_2L = "scout_last_best_2l"
        /** Endpoint marker for a candidate that scans its own gateway instead of dialling a pinned edge. */
        const val AUTO_ENDPOINT = "auto"
        /** Per-candidate budget for auto-scan candidates (the core has to find a gateway first). */
        const val AUTO_PROBE_TIMEOUT_MS: Long = 28_000L
        const val BEST_TTL_MS: Long = 12 * 60 * 60 * 1000L
        /** Wall-clock budget of the search that runs before every connect. */
        const val PRE_BUDGET_MS: Long = 60_000L
        const val PROBE_TIMEOUT_MS: Long = 16_000L
        const val MIN_PROBE_TIMEOUT_MS: Long = 6_000L
        const val PORT_WAIT_MS: Long = 8_000L
        /** Same, when the probe dials through the Psiphon road (two-layer link). */
        const val PORT_WAIT_ROAD_MS: Long = 18_000L
        const val MAX_CANDIDATES = 12
        const val PARALLEL = 3
        /** A measured link at or above this score ends the pre-connect search early (see LinkProbe.score):
         *  roughly 4 Mbit/s or more at 400 ms, or full throughput at up to ~650 ms. */
        const val STRONG_LINK_SCORE: Float = 0.62f
        const val RECHECK_TOP = 3
        const val SWITCH_MARGIN = 1.15f

        /** Ports the WARP edges answer WireGuard on (the core's own scan list, most-open first). */
        private val WG_PORTS = listOf(2408, 1701, 4500, 880, 908, 854, 500, 955)

        /** The best link of the last 12 hours, if any — seeded into the next search first. */
        fun loadSavedBest(context: Context, key: String = KEY_BEST): SavedBest? {
            val raw = try {
                getSettings(PlatformContext(context)).getString(key, "")
            } catch (_: Exception) {
                ""
            }
            val parts = raw.split("|")
            if (parts.size < 5) return null
            val ts = parts[4].trim().toLongOrNull() ?: return null
            if (System.currentTimeMillis() - ts > BEST_TTL_MS) return null
            val endpoint = parts[1].trim()
            if (!endpoint.contains(":") && endpoint != AUTO_ENDPOINT) return null
            return SavedBest(parts[0].trim().lowercase(), endpoint, parts[2].trim(), parts[3].trim())
        }

        fun rememberBest(context: Context, c: ScoutCandidate, key: String = KEY_BEST) {
            runCatching {
                getSettings(PlatformContext(context)).putString(key, "${c.protocol}|${c.endpoint}|${c.transport}|${c.label}|${System.currentTimeMillis()}")
            }
        }

        /** Clears the remembered link (an empty record reads as "none"). */
        fun forgetSavedBest(context: Context, key: String = KEY_BEST) {
            runCatching { getSettings(PlatformContext(context)).putString(key, "") }
        }

        /** Turns a remembered link back into a candidate the search can measure first. */
        fun savedAsCandidate(saved: SavedBest): ScoutCandidate? {
            if (!saved.endpoint.contains(":") && saved.endpoint != AUTO_ENDPOINT) return null
            return ScoutCandidate(label = saved.label.ifEmpty { saved.protocol.uppercase() }, endpoint = saved.endpoint, protocol = saved.protocol, transport = saved.transport)
        }

        /**
         * Cloudflare WARP edge addresses the cores answer on (MASQUE on 443, WireGuard on the
         * WARP ports). Spread over the documented ranges so a batch of three never probes the
         * same /24 twice.
         */
        private val EDGE_IPS = listOf(
            "162.159.192.1", "188.114.96.1", "162.159.193.1", "188.114.97.1", "162.159.195.1", "188.114.98.1",
            "162.159.192.5", "188.114.99.1", "162.159.193.5", "162.159.204.1", "162.159.195.5", "188.114.96.5",
            "188.114.97.250", "162.159.204.5", "188.114.98.5", "188.114.99.5",
        )
    }
}
