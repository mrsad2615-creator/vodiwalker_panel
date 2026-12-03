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
import kotlin.random.Random

/**
 * "Best & strongest connection" — the link scout.
 *
 * After a connect it spends up to [DEEP_BUDGET_MS] racing the current link against other
 * Cloudflare edges and transports: every candidate is a real core started on its own port
 * with a forced endpoint, measured through its SOCKS listener (latency + a short download)
 * and stopped again. Candidates run three at a time. The winner — only if it beats the
 * current link by a clear margin — is handed to the [Host], which moves the tunnel onto it
 * without dropping it. Afterwards the scout re-checks the current link and the best
 * alternatives every few minutes and switches again when something is clearly stronger.
 *
 * The last winner is remembered for [BEST_TTL_MS]; the controller starts the next session
 * on it directly, so even the first connect lands on the best known link.
 */
class ConnectionScout(private val context: Context, private val host: Host) {

    interface Host {
        /** Port the tunnel engine dials (the user-facing SOCKS port). */
        fun userPort(): Int

        /** Configuration the running core was started with. */
        fun sessionConfig(): AetherConfig

        /** Moves the tunnel onto [candidate] without dropping it; false when it had to roll back. */
        suspend fun switchTo(candidate: ScoutCandidate): Boolean

        /** False once the session has been stopped. */
        fun sessionLive(): Boolean
    }

    private data class Slot(val protocol: String, val transport: String, val port: Int, val label: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile
    private var running = false

    val isRunning: Boolean get() = running

    fun start(config: AetherConfig) {
        stop()
        running = true
        job = scope.launch {
            try {
                deepSearchThenWatch(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Scout] pass aborted: ${e.localizedMessage}")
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

    // ------------------------------------------------------------------ deep search + watch

    private suspend fun deepSearchThenWatch(config: AetherConfig) {
        val intervalSec = config.bestConnectionIntervalMin.coerceIn(3, 30) * 60
        var switches = 0
        var active: ScoutCandidate? = null
        var best: ScoutCandidate? = null
        var results: List<ScoutCandidate> = emptyList()
        var current: ScoutCandidate? = null

        val started = System.currentTimeMillis()
        val deadline = started + DEEP_BUDGET_MS
        val bytes = downloadBytes()
        val base = host.sessionConfig()
        val userPort = host.userPort()
        val ports = probePorts(userPort)

        publish(ScoutState(phase = ScoutPhase.SEARCHING, progress = 0f, tested = 0, total = MAX_CANDIDATES))
        current = measureCurrent(base, userPort, bytes, active)
        val candidates = buildCandidates(base)
        val total = candidates.size
        val measured = ArrayList<ScoutCandidate>(total)
        var tested = 0

        candidates.chunked(PARALLEL).forEach { batch ->
            if (!running || !host.sessionLive() || System.currentTimeMillis() > deadline) return@forEach
            val batchResults = coroutineScope {
                batch.mapIndexed { i, c -> async { probeCandidate(base, c, ports[i], bytes) } }.awaitAll()
            }
            measured += batchResults
            tested += batch.size
            results = measured.toList()
            publish(
                ScoutState(
                    phase = ScoutPhase.SEARCHING,
                    progress = (tested.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    tested = tested,
                    total = total,
                    candidates = results,
                    current = current,
                    switches = switches,
                ),
            )
        }
        if (!running || !host.sessionLive()) return

        val ranked = results.filter { it.ok }.sortedByDescending { it.score }
        val winner = pickWinner(ranked, current)
        best = winner
        val duration = System.currentTimeMillis() - started

        if (winner != null) {
            publish(ScoutState(phase = ScoutPhase.SWITCHING, progress = 1f, tested = tested, total = total, candidates = results, current = current, best = winner, switches = switches, lastDurationMs = duration))
            val ok = try {
                host.switchTo(winner)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Scout] switch error: ${e.localizedMessage}")
                false
            }
            if (ok) {
                switches += 1
                active = winner.copy(isCurrent = true)
                persistBest(winner)
                LogRepository.i("[Scout] tunnel moved to ${winner.label} ${winner.endpoint} (latency=${winner.latencyMs}ms kbps=${winner.kbps}) after ${duration / 1000}s")
            } else {
                LogRepository.w("[Scout] switch to ${winner.endpoint} failed -> keeping the current link")
                active = current?.copy(isCurrent = true)
            }
        } else {
            active = current?.copy(isCurrent = true)
            LogRepository.i("[Scout] deep search done in ${duration / 1000}s: ${if (ranked.isEmpty()) "no candidate answered" else "nothing beat the current link"}")
        }
        publish(ScoutState(phase = ScoutPhase.LOCKED, progress = 1f, tested = tested, total = total, candidates = results, current = current, best = best, activeLink = active, switches = switches, lastDurationMs = duration))

        // ---- background watch: every few minutes re-measure the current link and the top alternatives
        var pendingWinner: ScoutCandidate? = null
        while (running && host.sessionLive()) {
            var left = intervalSec
            while (left > 0 && running && host.sessionLive()) {
                publish(ScoutState(phase = ScoutPhase.KEEPING, progress = 1f, tested = tested, total = total, candidates = results, current = current, best = best, activeLink = active, nextCheckInSeconds = left, switches = switches, lastDurationMs = duration))
                delay(1_000)
                left -= 1
            }
            if (!running || !host.sessionLive()) break

            val cfg = host.sessionConfig()
            val now = measureCurrent(cfg, userPort, bytes, active).copy(isCurrent = true)
            current = now
            active = active?.copy(latencyMs = now.latencyMs, kbps = now.kbps, score = now.score, ok = now.ok, isCurrent = true) ?: now
            val alternatives = results.filter { it.ok && !it.isCurrent }.sortedByDescending { it.score }.take(RECHECK_TOP)
            val rechecked = coroutineScope {
                alternatives.mapIndexed { i, c -> async { probeCandidate(cfg, c, ports[i], bytes) } }.awaitAll()
            }
            results = mergeResults(results, rechecked)
            val win = pickWinner(rechecked.filter { it.ok }.sortedByDescending { it.score }, active)
            if (win == null) {
                pendingWinner = null
                publish(ScoutState(phase = ScoutPhase.KEEPING, progress = 1f, tested = tested, total = total, candidates = results, current = current, best = best, activeLink = active, nextCheckInSeconds = intervalSec, switches = switches, lastDurationMs = duration))
                continue
            }
            val dramatic = win.score > (active?.score ?: 0f) * 1.6f + 0.1f
            val confirmed = pendingWinner != null && pendingWinner.endpoint == win.endpoint && pendingWinner.protocol == win.protocol
            if (!dramatic && !confirmed) {
                pendingWinner = win
                LogRepository.i("[Scout] ${win.label} ${win.endpoint} leads once (${win.score} vs ${active?.score}); waiting for a second win before switching")
                publish(ScoutState(phase = ScoutPhase.KEEPING, progress = 1f, tested = tested, total = total, candidates = results, current = current, best = best, activeLink = active, nextCheckInSeconds = intervalSec, switches = switches, lastDurationMs = duration))
                continue
            }
            pendingWinner = null
            publish(ScoutState(phase = ScoutPhase.SWITCHING, progress = 1f, tested = tested, total = total, candidates = results, current = current, best = win, activeLink = active, switches = switches, lastDurationMs = duration))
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
                best = win
                persistBest(win)
                LogRepository.i("[Scout] background check moved the tunnel to ${win.label} ${win.endpoint}")
            } else {
                LogRepository.w("[Scout] background switch to ${win.endpoint} failed -> keeping the current link")
            }
            publish(ScoutState(phase = ScoutPhase.KEEPING, progress = 1f, tested = tested, total = total, candidates = results, current = current, best = best, activeLink = active, nextCheckInSeconds = intervalSec, switches = switches, lastDurationMs = duration))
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
            score = if (r.ok) LinkProbe.score(r.latencyMs, r.kbps) else 0f,
            ok = r.ok,
            isCurrent = true,
        )
    }

    /** Starts a throw-away core on [port] pinned to the candidate's edge, measures it, stops it. */
    private suspend fun probeCandidate(base: AetherConfig, cand: ScoutCandidate, port: Int, bytes: Int): ScoutCandidate {
        val probe = AetherProcessRunner(context)
        try {
            val cfg = probeConfig(base, cand)
            val outcome = withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                probe.start(cfg, "127.0.0.1:$port", onCodeRequired = {}, inputProvider = { "" })
                val waitUntil = System.currentTimeMillis() + PORT_WAIT_MS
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
            return cand.copy(ok = true, latencyMs = r.latencyMs, kbps = r.kbps, score = LinkProbe.score(r.latencyMs, r.kbps))
        } finally {
            runCatching { probe.release() }
        }
    }

    private fun probeConfig(base: AetherConfig, cand: ScoutCandidate): AetherConfig {
        val proto = runCatching { AetherProtocol.valueOf(cand.protocol.uppercase()) }.getOrDefault(base.protocol)
        return base.copy(
            protocol = proto,
            h2Mode = cand.transport == "h2",
            peer = cand.endpoint,
            wgPeer = if (proto == AetherProtocol.WG) cand.endpoint else "",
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
            upstreamProxyEnabled = false,
            shareHotspot = false,
            firewallMark = "",
            bestConnectionEnabled = false,
            instantConnect = false,
            scanMode = AetherScanMode.TURBO,
        )
    }

    // ------------------------------------------------------------------ candidates

    private fun buildCandidates(base: AetherConfig): List<ScoutCandidate> {
        val ips = EDGE_IPS.shuffled(Random(System.nanoTime()))
        val groups: List<List<Slot>> = when (base.protocol) {
            AetherProtocol.WG -> listOf(
                slots("wg", "udp", 2408, "WireGuard", 6),
                slots("masque", "h2", 443, "MASQUE H2", 3),
                slots("masque", "h3", 443, "MASQUE H3", 3),
            )
            AetherProtocol.GOOL -> listOf(
                slots("masque", "h2", 443, "MASQUE H2", 4),
                slots("masque", "h3", 443, "MASQUE H3", 3),
                slots("wg", "udp", 2408, "WireGuard", 5),
            )
            AetherProtocol.MASQUE -> if (base.h2Mode) listOf(
                slots("masque", "h2", 443, "MASQUE H2", 4),
                slots("masque", "h3", 443, "MASQUE H3", 3),
                slots("wg", "udp", 2408, "WireGuard", 5),
            ) else listOf(
                slots("masque", "h3", 443, "MASQUE H3", 4),
                slots("masque", "h2", 443, "MASQUE H2", 3),
                slots("wg", "udp", 2408, "WireGuard", 5),
            )
            else -> emptyList()
        }
        return interleave(groups).take(MAX_CANDIDATES).mapIndexed { i, slot ->
            ScoutCandidate(
                label = slot.label,
                endpoint = "${ips[i % ips.size]}:${slot.port}",
                protocol = slot.protocol,
                transport = slot.transport,
            )
        }
    }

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
        runCatching {
            getSettings(PlatformContext(context)).putString(KEY_BEST, "${c.protocol}|${c.endpoint}|${c.transport}|${c.label}|${System.currentTimeMillis()}")
        }
    }

    data class SavedBest(val protocol: String, val endpoint: String, val transport: String, val label: String)

    companion object {
        const val KEY_BEST = "scout_last_best"
        const val BEST_TTL_MS: Long = 12 * 60 * 60 * 1000L
        const val DEEP_BUDGET_MS: Long = 55_000L
        const val PROBE_TIMEOUT_MS: Long = 16_000L
        const val PORT_WAIT_MS: Long = 8_000L
        const val MAX_CANDIDATES = 12
        const val PARALLEL = 3
        const val RECHECK_TOP = 3
        const val SWITCH_MARGIN = 1.15f

        /** The best link of the last 12 hours, if any — the next session starts on it directly. */
        fun loadSavedBest(context: Context): SavedBest? {
            val raw = try {
                getSettings(PlatformContext(context)).getString(KEY_BEST, "")
            } catch (_: Exception) {
                ""
            }
            val parts = raw.split("|")
            if (parts.size < 5) return null
            val ts = parts[4].trim().toLongOrNull() ?: return null
            if (System.currentTimeMillis() - ts > BEST_TTL_MS) return null
            val endpoint = parts[1].trim()
            if (!endpoint.contains(":")) return null
            return SavedBest(parts[0].trim().lowercase(), endpoint, parts[2].trim(), parts[3].trim())
        }

        /** Clears the remembered link (an empty record reads as "none"). */
        fun forgetSavedBest(context: Context) {
            runCatching { getSettings(PlatformContext(context)).putString(KEY_BEST, "") }
        }

        /**
         * Cloudflare WARP edge addresses the cores answer on (MASQUE on 443, WireGuard on 2408).
         * Spread over the documented ranges so a batch of three never probes the same /24 twice.
         */
        private val EDGE_IPS = listOf(
            "162.159.192.1", "188.114.96.1", "162.159.193.1", "188.114.97.1", "162.159.195.1", "188.114.98.1",
            "162.159.192.5", "188.114.99.1", "162.159.193.5", "162.159.204.1", "162.159.195.5", "188.114.96.5",
        )
    }
}
