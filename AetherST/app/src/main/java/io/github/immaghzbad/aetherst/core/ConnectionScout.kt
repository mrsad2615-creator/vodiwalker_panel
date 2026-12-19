package io.github.immaghzbad.aetherst.core

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.PowerManager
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
import io.github.immaghzbad.aetherst.shared.model.ScoutSample
import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * "Best & strongest connection" — the link scout.
 *
 * Phase 1, BEFORE the tunnel connects ([searchBeforeConnect], run inside the connect so the
 * user watches the search): compatible protocol/transport/edge routes are raced through real cores,
 * at most [PARALLEL] at a time, each started on its own port pinned to one route and measured through
 * its SOCKS listener (median latency of three requests, request failures, a short download). A
 * core that finishes frees its slot for the next edge at once, so the search never waits for the
 * slowest edge of a wave, and a lossy edge keeps its handshake window ([PROBE_TIMEOUT_MS]) instead
 * of being declared dead while the handshake is still being retransmitted. The strongest core is
 * kept alive and handed to the controller, which adopts it as the session (no second handshake)
 * the rest are stopped. When nothing answers the controller does a normal (scanning) connect.
 * The whole search is bounded by [PRE_BUDGET_MS] and ends early once a link is clearly strong.
 *
 * Phase 2, AFTER the connect ([startWatching]): an idle/healthy session is left alone apart from its small health
 * check. A search runs once after Turbo connects, on the optional 30 min / 1 h schedule, or when the live path fades;
 * it yields to active downloads. A verified, materially faster route can replace the live one through the [Host]
 * without a gap when make-before-break is available; otherwise cross-protocol switches are declined. No test download
 * runs on an idle session outside an explicitly requested search.
 *
 * The last winners are remembered for [TOP_TTL_MS] and seeded first into the next search.
 */
class ConnectionScout(private val context: Context, private val host: Host) {
    interface Host {
        /** Port the tunnel engine dials (the user-facing SOCKS port). */
        fun userPort(): Int

        /** Port of the session core right now (0 before the connect): never handed to a probe. */
        fun activeCorePort(): Int = 0

        /** The edge the session runs on right now (name and endpoint), when the host knows it — for the card and the baseline. */
        fun activeEdge(): ScoutCandidate? = null

        /** True while the Psiphon chain rides on the link: a switch then costs the chain its tunnels. */
        fun chainUp(): Boolean = false

        /** Where the engine's flows went (direct / chain / udp) since the mux came up; empty when unknown. */
        fun flowsSummary(): String = ""

        /** Ports a core of this session still holds (session, hot standby, draining): never handed to a probe. */
        fun busyPorts(): Set<Int> = emptySet()

        /** Configuration the running core was started with. */
        fun sessionConfig(): AetherConfig

        /**
         * Moves the tunnel onto [candidate] without dropping it; false when it had to roll back. With [live]
         * (the measured core itself, still running) the controller takes ownership of it as soon as this is
         * called: it adopts it as the session core, or releases it when the switch does not happen.
         */
        suspend fun switchTo(candidate: ScoutCandidate, live: LiveCore?): Boolean

        /** True while the connect attempt or the running session is still alive. */
        fun sessionLive(): Boolean

        /** Address the cores bind on ("127.0.0.1", or "0.0.0.0" while the hotspot is shared). */
        fun bindHost(): String = "127.0.0.1"

        /**
         * Bytes per second the device is downloading through the tunnel right now (the dashboard's own figure),
         * 0 when unknown. The agent reads it so it never judges the link — nor launches probes next to it —
         * while the user's own download is filling the link.
         */
        fun userDownloadBps(): Long = 0L

        /**
         * Best effort: restores the explicitly selected Psiphon chain when the direct path is silent or confirmed
         * unusably weak and no measured direct candidate was selected. False when unavailable; never throws.
         */
        suspend fun chainFallback(): Boolean = false

        /** Flip the tunnel back to the link before the last switch while it is still warm (see the agent's ladder). */
        suspend fun fallbackToStandby(): Boolean = false

        /** The new link proved itself: the standby is let go. */
        fun releaseStandby() {}

        /** A route the host set aside after it faded: never handed a probe core while it sits out. */
        fun edgeQuarantined(candidate: ScoutCandidate): Boolean = false

        /** The agent found the live link degraded or silent: the host sets the edge aside and starts recovery. */
        fun linkFaded(reason: String, silent: Boolean = false) {}

        /** The live link answered at [rttMs] (after a fade or switch): slow answers do not end the notice. */
        fun linkAnswering(rttMs: Int) {}
    }

    /** Outcome of the pre-connect search: the strongest measured route plus every measurement. */
    data class SearchResult(
        val winner: ScoutCandidate?,
        val results: List<ScoutCandidate>,
        val tested: Int,
        val durationMs: Long,
    )

    /**
     * The winning probe core, still running: it was validated by real traffic during the search and is
     * already on the strongest measured route. The controller adopts it as the session core instead of
     * a second handshake (which WARP egress too often fails to confirm). [httpPort] is the HTTP proxy
     * it exposes — the Psiphon chain's upstream.
     */
    class LiveCore(val runner: AetherProcessRunner, val candidate: ScoutCandidate, val config: AetherConfig, val port: Int, val httpPort: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** A finished probe: its core process, the config it runs with and the measured candidate. */
    private class Probe(val runner: AetherProcessRunner, val cfg: AetherConfig, val port: Int, val httpPort: Int, val candidate: ScoutCandidate)

    /** Probe cores whose listener is up and whose measurement is running: the search is not given up while any is. */
    private val listeningProbes = java.util.concurrent.atomic.AtomicInteger()

    /** SOCKS and HTTP ports of probes that are starting/running, including cores not listening yet. */
    private val activeProbePorts = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    /** The strongest probe core of the current search, kept alive so it can become the session. */
    @Volatile
    private var kept: Probe? = null

    /**
     * The second-strongest core of the current search, also kept alive: when the best one stops answering
     * (the :1701 edges of 1.17.2 died within seconds of their throughput burst) the runner-up takes its place at
     * once, instead of every measured core being gone and the connect falling back to an unmeasured one.
     */
    @Volatile
    private var spare: Probe? = null

    @Volatile
    private var running = false

    /** Set by the controller when the live link is degraded: the countdown ends and a search runs now. */
    @Volatile
    private var recheckNow = false
    @Volatile
    private var recheckUrgent = false
    @Volatile
    private var recheckSilent = false
    /** Wakes the agent's tick at once (a re-check asked from outside: the heartbeat, the mux's refusals). */
    private val recheckSignal = Channel<Unit>(Channel.CONFLATED)

    val isRunning: Boolean get() = running

    // ------------------------------------------------------------------ phase 1: search before the connect

    /**
     * Measures compatible protocol/transport/edge routes with short-lived cores and returns the strongest one. Runs inside
     * the caller's connect coroutine (so cancelling the connect cancels the search) and never
     * spends more than about [budgetMs]; it ends after the first wave once a link is clearly strong.
     * The strongest core stays alive for [takeCore].
     */
    suspend fun searchBeforeConnect(config: AetherConfig, seeds: List<ScoutCandidate> = emptyList(), budgetMs: Long = PRE_BUDGET_MS): SearchResult {
        val started = System.currentTimeMillis()
        Bridge.scoutCountdown.value = 0
        val deadline = started + budgetMs
        // Keep the network classification stable for this search: candidate count, request size and confirmation
        // policy must not disagree if Android changes the active network midway through a repeated lookup.
        val metered = isMetered()
        val bytes = downloadBytes(metered)
        val base = host.sessionConfig()
        val bindHost = host.bindHost()
        // Drop cores left from an earlier search before sampling free sockets; otherwise a busy port pool can look
        // exhausted even though this scout itself is about to release two retained probe cores.
        releaseCore()
        val possiblePorts = probePorts(host.userPort()).filter { it !in host.busyPorts() && it !in activeProbePorts }
        val pool = LocalPortAvailability.bindablePortPairs(bindHost, possiblePorts, PROBE_HTTP_PORT_OFFSET)
        // Edges that failed repeatedly on this device sit out the first part of the pre-connect search (cooldown,
        // see LinkIntelligence.EdgeMemory); the budget goes to the ones that answered before.
        val memory = LinkIntelligence.Memory.load(context)
        val candidates = memory.rank(buildCandidates(base, seeds, metered), System.currentTimeMillis(), MAX_CANDIDATES)
            .filter { !host.edgeQuarantined(it) }
        val total = candidates.size
        val requiredFamilies = candidates.map(ScoutRoutePlanner::familyKey).toSet()
        val payloadBudgetBytes = preconnectPayloadBudgetBytes(metered, total)
        val confirmationThreshold = preconnectConfirmAboveScore(metered)
        ConnectionQualityDiagnostics.log(
            "search_started",
            "mode" to "preconnect",
            "reason" to "connect",
            "candidate_count" to total,
            "family_count" to requiredFamilies.size,
            "probe_slots" to pool.size,
            "metered" to metered,
            "probe_download_budget_bytes" to payloadBudgetBytes,
        )
        val measured = ArrayList<ScoutCandidate>(total)
        // A route with a single lucky response should not outrank a repeatable measurement with the same score.
        // Keep reliability fixed for this search; only the current measurement confidence changes while probes finish.
        val reliabilityByRoute = candidates.associate { candidate ->
            ScoutRoutePlanner.routeKey(candidate) to (memory[candidate]?.reliability ?: 0.5f)
        }
        fun candidateUtility(candidate: ScoutCandidate): Float = LinkIntelligence.utility(
            candidate,
            reliability = reliabilityByRoute[ScoutRoutePlanner.routeKey(candidate)] ?: 0.5f,
        )
        publish(ScoutState(phase = ScoutPhase.SEARCHING, progress = 0f, tested = 0, total = total, candidates = emptyList()))
        if (total == 0 || pool.isEmpty()) {
            val duration = System.currentTimeMillis() - started
            ConnectionQualityDiagnostics.logSearch(
                event = "search_result",
                mode = "preconnect",
                reason = if (total == 0) "no_candidates" else "no_probe_ports",
                outcome = "skipped",
                elapsedMs = duration,
                candidateLimit = total,
                candidates = emptyList(),
                extraFields = listOf("probe_slots" to pool.size),
            )
            LogRepository.w("[Scout] no compatible routes or free probe ports -> skipping this search")
            publish(ScoutState(phase = ScoutPhase.IDLE, progress = 1f, tested = 0, total = total, lastDurationMs = duration))
            return SearchResult(null, emptyList(), 0, duration)
        }

        // Bounded window: at most [PARALLEL] probe cores at any time, and a slot freed by a finished probe goes
        // to the next edge at once (a wave of six used to wait for its slowest edge before starting the next).
        val window = Semaphore(PARALLEL)
        // Ports of the probes still running; a new probe never lands on one of them.
        val busyPorts: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val lock = Any()
        // Set once a measured link is strong enough: the edges not started yet are skipped.
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val strongStop = java.util.concurrent.atomic.AtomicBoolean(false)
        // When the last measurement finished: a link is dialled fresh only while its measurement is this recent.
        var lastMeasuredAt = started

        suspend fun runOne(c: ScoutCandidate) {
            val timeout = if (c.endpoint == AUTO_ENDPOINT) min(AUTO_PROBE_TIMEOUT_MS, budgetLeft(deadline)) else min(if (c.protocol.equals("gool", ignoreCase = true)) PORT_WAIT_GOOL_MS else PROBE_TIMEOUT_MS, budgetLeft(deadline))
            val port = synchronized(lock) {
                val taken = busyPorts + activeProbePorts + heldPorts() + host.busyPorts() + setOfNotNull(host.activeCorePort())
                pool.firstOrNull { it !in taken }?.also { busyPorts += it }
            } ?: run {
                LogRepository.w("[Scout] no unoccupied probe port for ${c.endpoint} -> skipping this probe rather than reusing a live core's port")
                return
            }
            val httpPort = port + PROBE_HTTP_PORT_OFFSET
            activeProbePorts += port
            activeProbePorts += httpPort
            try {
                val p = probeCandidate(
                    base,
                    c,
                    port,
                    bindHost,
                    bytes,
                    timeout,
                    deadlineAtStart = deadline,
                    confirmationThreshold = confirmationThreshold,
                    // A route at/above the RTT promotion ceiling can never win, so skip its payload download.
                    gate = { latencyMs -> LinkJudgement.hasUsableLatency(latencyMs) },
                    maxDownloadRequests = candidateDownloadRequestLimit(metered),
                )
                // The cores to stop once the bookkeeping is done: stopping one waits for its process, never under the lock.
                var retired: Probe? = null
                val snapshot = synchronized(lock) {
                    measured += p.candidate
                    lastMeasuredAt = System.currentTimeMillis()
                    val prev = kept
                    val prevSpare = spare
                    if (LinkIntelligence.isPromotionEligible(p.candidate) &&
                        (prev == null || candidateUtility(p.candidate) > candidateUtility(prev.candidate))
                    ) {
                        // The two strongest cores stay alive (the best becomes the session, the runner-up is its
                        // stand-in); every other probe is released now.
                        retired = prevSpare
                        spare = prev
                        kept = p
                        LogRepository.i(
                            "[Scout] ${p.candidate.label} ${p.candidate.endpoint} is the strongest so far (latency=${p.candidate.latencyMs}ms " +
                                "kbps=${p.candidate.kbps} score=${(p.candidate.score * 100).toInt()}%) -> its core is kept as the session candidate" +
                                (prev?.let { ", ${it.candidate.endpoint} stays as the runner-up" } ?: ""),
                        )
                    } else if (LinkIntelligence.isPromotionEligible(p.candidate) &&
                        (prevSpare == null || candidateUtility(p.candidate) > candidateUtility(prevSpare.candidate))
                    ) {
                        retired = prevSpare
                        spare = p
                        LogRepository.i("[Scout] ${p.candidate.label} ${p.candidate.endpoint} (score=${(p.candidate.score * 100).toInt()}%) is the runner-up -> its core stays alive as the stand-in")
                    } else {
                        retired = p
                    }
                    measured.toList()
                }
                retired?.let { old -> runCatching { old.runner.release() }; LinkProbe.forgetPort(old.port) }
                publish(
                    ScoutState(
                        phase = ScoutPhase.SEARCHING,
                        progress = if (total > 0) (snapshot.size.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 1f,
                        tested = snapshot.size,
                        total = total,
                        candidates = snapshot,
                    ),
                )
                // Faster connect: a link that is already strong ends the search instead of measuring every edge.
                val bestSoFar = snapshot.filter { LinkIntelligence.isPromotionEligible(it) }.maxByOrNull(::candidateUtility)
                if (bestSoFar != null && shouldStopPreconnectSearch(bestSoFar, snapshot.size, snapshot, requiredFamilies)) {
                    strongStop.set(true)
                    stop.set(true)
                    LogRepository.i(
                        "[Scout] strong link after ${snapshot.size} of $total probes (${bestSoFar.label} ${bestSoFar.endpoint}, " +
                            "latency=${bestSoFar.latencyMs}ms kbps=${bestSoFar.kbps} score=${(bestSoFar.score * 100).toInt()}%) -> no more edges start, the probes in flight finish and the connect follows",
                    )
                }
            } finally {
                activeProbePorts -= port
                activeProbePorts -= httpPort
                busyPorts -= port
            }
        }

        // Hard bound: new probes stop starting at the deadline, and the ones still running (a handshake that is
        // retransmitting, a download in flight) are cut this much later; whatever was measured by then is the result.
        // Every edge gets its own coroutine at once; the semaphore keeps only [PARALLEL] of them measuring.
        val probes = ArrayList<Job>()
        val searchCompletedWithinBudget = withTimeoutOrNull(budgetMs + PRE_TAIL_MS) {
            coroutineScope {
                candidates.forEach { c ->
                    probes += launch {
                        window.withPermit {
                            if (!host.sessionLive() || stop.get() || System.currentTimeMillis() > deadline) return@withPermit
                            runOne(c)
                        }
                    }
                }
                // A response without a usable data plane is not a scout success: once every candidate finishes
                // without one, return immediately; otherwise stop waiting at the route-sensitive give-up point when
                // no listener remains. The device log had one 3.7 Mbps probe with a 2 s cold RTT, no usable winner,
                // and still paid the entire 17 s pre-search budget.
                launch {
                    // GOOL's probes need longer before their listener is up (see PORT_WAIT_GOOL_MS), so the give-up waits longer too.
                    val giveUpAt = started + (budgetMs * (if (candidates.any { it.protocol.equals("gool", ignoreCase = true) }) 0.86f else PRE_GIVEUP_SHARE)).toLong()
                    var loggedWaitingForMeasurement = false
                    while (isActive) {
                        val measuredSnapshot = synchronized(lock) { measured.toList() }
                        val hasUsableCandidate = measuredSnapshot.any { LinkIntelligence.isPromotionEligible(it) }
                        val listeningNow = listeningProbes.get()
                        val activeProbesNow = probes.count { it.isActive }
                        val giveUpReached = System.currentTimeMillis() >= giveUpAt
                        if (shouldEndPreconnectSearch(measuredSnapshot, listeningNow, activeProbesNow, giveUpReached)) {
                            if (activeProbesNow == 0) {
                                if (!hasUsableCandidate) {
                                    LogRepository.i("[Scout] all candidate probes finished without a usable route -> the core's own hunt takes over")
                                }
                            } else {
                                val elapsedSec = ((System.currentTimeMillis() - started) / 1000L).toInt()
                                LogRepository.w("[Scout] no usable route after ${elapsedSec}s and no listener is measuring -> giving the search up; the core's own hunt takes over")
                                probes.forEach { it.cancel() }
                            }
                            stop.set(true)
                            return@launch
                        }
                        if (giveUpReached && !hasUsableCandidate && listeningNow > 0 && !loggedWaitingForMeasurement) {
                            val elapsedSec = ((giveUpAt - started) / 1000L).toInt()
                            LogRepository.i("[Scout] no usable route yet after ${elapsedSec}s, but $listeningNow edge(s) are up and measuring -> they keep the rest of the budget")
                            loggedWaitingForMeasurement = true
                        }
                        delay(250)
                    }
                }
                // A strong link is found: the probes still in flight get [STRONG_GRACE_MS] to finish a measurement
                // that is already running (it may hold a better edge), then the ones still handshaking are cut.
                // Waiting them out added 10-15 s to every connect on a good carrier (1.17.2: keeper measured at
                // 02:42:45, the search still running at 02:43:03).
                launch {
                    while (isActive && !stop.get()) delay(200)
                    if (!isActive) return@launch
                    if (strongStop.get()) delay(STRONG_GRACE_MS)
                    if (stop.get() && probes.any { it.isActive }) {
                        val running = probes.count { it.isActive }
                        if (strongStop.get()) {
                            LogRepository.i("[Scout] strong link found -> cutting the $running probe(s) still in flight after ${STRONG_GRACE_MS / 1000.0}s")
                        }
                        probes.forEach { it.cancel() }
                    }
                }
            }
            true
        } ?: false
        // A kept core that stopped answering while the rest was measured is no session candidate.
        // The runner-up is checked first: when it answers, it takes the best one's place at once (no second
        // search, no unmeasured edge) — the best core is still given its one chance after that.
        // The search's verdicts go into the edge memory like a live wave's (the pre-search never used to record,
        // so an edge that measured well and died a moment later was ranked first again every connect: 1.17.2's
        // :1701 edges). A kept core that stopped answering is recorded as a failure on top of its hit.
        measured.forEach { memory.record(it) }
        fun died(p: Probe) = memory.recordLost(p.candidate)
        // Edges whose core failed the alive check below: measured well a moment ago, but not what a connect is pinned on.
        val lostEdges = HashSet<String>()
        // One round trip, then one more after a moment: a core whose tunnel is re-establishing ("WireGuard tunnel
        // ended ... reconnecting", two seconds on 1.17.3) answers the second one; its edge was measured a moment ago.
        suspend fun alivePing(probe: Probe, tag: String): Int {
            val first = runCatching { LinkProbe.ping(probe.port, "$tag ${probe.candidate.endpoint}") }.getOrDefault(-1)
            if (first >= 0) return first
            delay(1_500L)
            return runCatching { LinkProbe.ping(probe.port, "$tag-retry ${probe.candidate.endpoint}") }.getOrDefault(-1)
        }
        val spareProbe = spare
        if (spareProbe != null) {
            val rtt = alivePing(spareProbe, "stand-in")
            if (rtt < 0) {
                LogRepository.w("[Scout] the runner-up core on ${spareProbe.candidate.endpoint} stopped answering -> releasing it")
                lostEdges += ScoutRoutePlanner.routeKey(spareProbe.candidate)
                spare = null
                runCatching { spareProbe.runner.release() }
                LinkProbe.forgetPort(spareProbe.port)
                died(spareProbe)
            }
        }
        val survivor = kept
        if (survivor != null) {
            // Alive check only (one round trip): the kept core was measured with a steady-state download a moment ago.
            val rtt = alivePing(survivor, "keep")
            if (rtt < 0) {
                LogRepository.w("[Scout] the kept core on ${survivor.candidate.endpoint} stopped answering (two probes 1.5s apart) -> releasing it")
                lostEdges += ScoutRoutePlanner.routeKey(survivor.candidate)
                kept = null
                runCatching { survivor.runner.release() }
                LinkProbe.forgetPort(survivor.port)
                died(survivor)
                val standIn = spare
                if (standIn != null) {
                    kept = standIn
                    spare = null
                    LogRepository.w("[Scout] the runner-up ${standIn.candidate.label} ${standIn.candidate.endpoint} (latency=${standIn.candidate.latencyMs}ms kbps=${standIn.candidate.kbps}) takes over as the session candidate -> no new search")
                }
            }
        }
        LinkIntelligence.save(context, memory, LinkIntelligence.Tuning.load(context))
        val ranked = measured.filter { LinkIntelligence.isPromotionEligible(it) }.sortedByDescending(::candidateUtility)
        // The winner must be a link whose core is alive: the best measured one when its core answered, else the
        // runner-up that just took over. A measured link with no core is only dialled fresh when the measurement
        // is recent enough (see below) and nothing alive outranks it.
        // No core alive: the best measured edge that did not just fail its alive check is dialled fresh (1.17.2:
        // the dead :1701 keeper was either pinned again or, past 12 s from the search's start, dropped for a
        // 34 s unmeasured connect). The age counts from the last measurement, not from the search's start.
        var winner = ranked.firstOrNull { ScoutRoutePlanner.routeKey(it) !in lostEdges }
        if (winner != null && kept == null) {
            if (System.currentTimeMillis() - lastMeasuredAt > KEPT_CORE_MAX_AGE_MS) {
                LogRepository.w("[Scout] the best measured link lost its core and the measurement is old -> not pinning it")
                winner = null
            }
        }
        val alive = kept
        if (alive != null && winner != null && ScoutRoutePlanner.routeKey(winner) != ScoutRoutePlanner.routeKey(alive.candidate)) {
            // The runner-up took over: the search's result follows the core that is actually alive.
            winner = alive.candidate
        }
        val duration = System.currentTimeMillis() - started
        val tested = measured.size
        ConnectionQualityDiagnostics.logSearch(
            event = "search_result",
            mode = "preconnect",
            reason = "connect",
            outcome = if (winner == null) "no_candidate" else "winner",
            elapsedMs = duration,
            candidateLimit = total,
            candidates = measured,
            winner = winner,
            extraFields = listOf(
                "probe_slots" to pool.size,
                "retained_core" to (kept != null),
                "probe_download_budget_bytes" to payloadBudgetBytes,
                "budget_ms" to budgetMs,
                "tail_ms" to PRE_TAIL_MS,
                "budget_exhausted" to !searchCompletedWithinBudget,
            ),
        )
        LogRepository.i(
            "[Scout] pre-connect search finished in ${duration / 1000}s: tested=$tested of $total usable=${ranked.size}" +
                (winner?.let { " -> ${it.label} ${it.endpoint} latency=${it.latencyMs}ms kbps=${it.kbps}" } ?: " -> no usable measured route") +
                (if (kept != null) " (its core is kept alive as the session)" else ""),
        )
        publish(
            ScoutState(
                // No route met the data-plane floor: do not claim a measured winner; the configured connect follows.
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

    /** Hands the kept core over exactly once; null when no core is alive. The runner-up core is released here. */
    fun takeCore(): LiveCore? {
        val k = kept ?: run { releaseSpare(); return null }
        kept = null
        releaseSpare()
        return LiveCore(k.runner, k.candidate, k.cfg, k.port, k.httpPort)
    }

    /** The runner-up of the last search, kept up as a warm standby; handed over once when the live link goes silent. */
    @Volatile
    private var warmStandby: Probe? = null

    fun takeWarmStandby(): LiveCore? {
        val s = warmStandby ?: return null
        warmStandby = null
        return LiveCore(s.runner, s.candidate, s.cfg, s.port, s.httpPort)
    }

    /**
     * The runner-up core of the last search, handed over once, when the controller could not adopt the best one
     * (it stopped answering between the search's last check and the adoption). Null when there is none.
     */
    fun takeStandIn(): LiveCore? {
        val s = spare ?: return null
        spare = null
        return LiveCore(s.runner, s.candidate, s.cfg, s.port, s.httpPort)
    }

    /** Releases the kept core and its stand-in (connect cancelled, stale attempt, or the controller did not adopt it). */
    fun releaseCore() {
        warmStandby?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
        warmStandby = null
        kept?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
        kept = null
        releaseSpare()
    }

    private fun releaseSpare() {
        spare?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
        spare = null
    }

    /**
     * Ports of the cores this scout keeps alive between searches (the kept one, its stand-in, the warm standby).
     * A probe never lands on one of them: the core there is alive, so the new core dies on "Address already in
     * use" — or worse, the new probe's port check sees the old core's listener and measures the old core's edge
     * under the new candidate's name (1.18.0 log: 1831 "Address already in use"; 1818 ms and 181 ms for one edge).
     */
    private fun heldPorts(): Set<Int> {
        val ports = HashSet<Int>()
        listOfNotNull(kept, spare, warmStandby).forEach { probe ->
            if (probe.port > 0) ports += probe.port
            if (probe.httpPort > 0) ports += probe.httpPort
        }
        return ports
    }

    /** Ports unavailable to a session switch while this scout has probes starting, running, or retained. */
    fun reservedPorts(): Set<Int> = activeProbePorts.toSet() + heldPorts()

    // ------------------------------------------------------------------ phase 2: watch after the connect

    /** Starts the background re-searches for a tunnel that is up (on [SearchResult.winner] or on the normal link). */
    fun startWatching(config: AetherConfig, initial: SearchResult) {
        job?.cancel()
        running = true
        recheckNow = false
        recheckUrgent = false
        recheckSilent = false
        // Turbo connects first; once the usable session is live, start a light optimization pass in the background.
        // It is non-urgent and will yield to an active user download.
        if (config.turboConnect) requestRecheck(urgent = false)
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

    /** Ends the countdown of the running watch: urgent recovery starts on the next tick; startup optimization may yield. */
    fun requestRecheck(silent: Boolean = false, urgent: Boolean = true) {
        if (!running) return
        recheckNow = true
        recheckUrgent = recheckUrgent || urgent || silent
        recheckSilent = recheckSilent || silent
        recheckSignal.trySend(Unit)
    }

    /** Physical Internet underlay, not the VPN Network that carries the user's TUN traffic. */
    @Suppress("DEPRECATION")
    private fun networkUp(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            fun physicalInternet(network: android.net.Network): Boolean {
                val caps = cm.getNetworkCapabilities(network) ?: return false
                return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)
            }
            val active = cm.activeNetwork
            if (active?.let(::physicalInternet) == true) return true
            // The public SDK cannot enumerate a VPN's underlying-network list; do not rely on an API-hidden property.
            // A separately available physical Internet network is enough to let the process-bound probes proceed.
            cm.allNetworks.any(::physicalInternet)
        } catch (e: Exception) {
            LogRepository.w("[Scout] could not confirm a physical underlay ($e) -> waiting instead of probing through the VPN")
            false
        }
    }

    fun stop() {
        running = false
        recheckNow = false
        recheckUrgent = false
        recheckSilent = false
        warmStandby?.let { runCatching { it.runner.release() } }
        warmStandby = null
        job?.cancel()
        job = null
        releaseCore()
        Bridge.scoutState.value = ScoutState(phase = ScoutPhase.IDLE)
        Bridge.scoutCountdown.value = 0
    }

    private suspend fun watch(config: AetherConfig, initial: SearchResult) {
        val intervalSec = config.bestConnectionIntervalMin.coerceIn(30, 60) * 60
        val userPort = host.userPort()
        // The agent deliberately probes the session core's SOCKS port, not the user-facing mux: with a Psiphon
        // chain the mux measures Psiphon egress, which cannot tell whether the direct WireGuard/GOOL underlay is
        // alive. Chain egress and direct-underlay health are separate signals; the flow summary reports which roads
        // actually carried application traffic.
        fun linkPort(): Int = host.activeCorePort().takeIf { it > 0 } ?: userPort
        val metered = isMetered()

        var switches = 0
        var results = initial.results
        val tested = initial.tested
        val total = initial.results.size.coerceAtLeast(1)
        var best = initial.winner
        // The link in use, named: a connect that did not come from a search (an adopted warm core, turbo, the plain
        // connect) still runs on an edge, and the agent's card and baseline need it — not "—" (1.17.0).
        var active = initial.winner?.copy(isCurrent = true) ?: host.activeEdge()?.copy(isCurrent = true)
        var current = active
        // The link as it measured when it was locked on — or last switched in. The agent compares the live link
        // against it (latency every tick, throughput now and then), so a link that faded is seen as faded even
        // though it still answers — the locked-on score itself never hides a drop again.
        var baseline = active
        var weak = false
        var liveRtt = -1
        var reason: String? = null
        var searches = 0
        // The agent's memory of every edge this device has measured (persisted), and its self-tuning thresholds.
        val memory = LinkIntelligence.Memory.load(context)
        val tuning = LinkIntelligence.Tuning.load(context)
        // The escalation ladder: a faded link that one search could not replace is searched wider next time.
        var level = 0
        // How many looks a faded link has already been given without a replacement: each one waits longer.
        var fadedRetries = 0
        // Turbo gets one post-connect pass that may move from a usable path to a clearly stronger one.
        var turboOptimizationPending = config.turboConnect
        // The agent's live history of the link (newest last) for the layered chart on the card.
        val history = ArrayList<ScoutSample>()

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
            linkWeak = weak,
            liveRttMs = liveRtt,
            agentReason = reason,
            agentChecks = searches,
            agentLevel = level,
            history = history,
            memoryEdges = memory.size,
            memoryProven = memory.provenCount(),
        )

        publish(state(ScoutPhase.KEEPING, intervalSec))
        Bridge.scoutCountdown.value = intervalSec

        // Ports held by probe cores right now: a wave never hands one of them out again (a core started on a taken
        // port dies on "Address already in use", and its measurement would have read the other core's edge).
        val livePorts: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        fun release(p: Probe) {
            runCatching { p.runner.release() }
            livePorts -= p.port
            LinkProbe.forgetPort(p.port)
        }

        /**
         * One wave of probes: the session's strongest compatible routes so far (never the one in use) filled up with fresh
         * ones, at most [parallel] cores at a time. A recovery wave can cancel the unfinished probes as soon as one
         * measured replacement is good enough; the current session keeps carrying traffic while those small tests run.
         */
        suspend fun probeWave(
            cfg: AetherConfig,
            excluded: Set<String>,
            width: Int,
            parallel: Int,
            bytes: Int,
            gate: suspend (Int) -> Boolean,
            measurementBudgetMs: Long,
            callTimeoutSec: Long,
            minimumThroughputSamples: Int,
            stopWhenUseful: (ScoutCandidate) -> Boolean,
        ): List<Probe> {
            val nowMs = System.currentTimeMillis()
            // The session's strongest compatible routes so far (never the one in use), then the fresh ones — ordered by what
            // every edge has delivered on this device before (LinkIntelligence.Memory.rank): proven edges first,
            // the ones in cooldown after repeated failures last.
            val known = memory.rank(
                results
                    .filter { it.ok && ScoutRoutePlanner.supportsCandidate(cfg, it) && ScoutRoutePlanner.routeKey(it) !in excluded && !host.edgeQuarantined(it) }
                    .distinctBy(ScoutRoutePlanner::routeKey)
                    .sortedByDescending { LinkIntelligence.utility(it, memory[it]?.reliability ?: 0.5f) }
                    .take(RECHECK_TOP) + buildCandidates(cfg, emptyList()).filter { c -> ScoutRoutePlanner.routeKey(c) !in excluded && results.none { r -> r.ok && ScoutRoutePlanner.routeKey(r) == ScoutRoutePlanner.routeKey(c) } },
                nowMs,
                width,
            ).filter { !host.edgeQuarantined(it) }
            val sessionPort = host.activeCorePort()
            val bindHost = host.bindHost()
            val possiblePorts = probePorts(userPort).filter {
                it != sessionPort && it !in livePorts && it !in activeProbePorts && it !in heldPorts() && it !in host.busyPorts()
            }
            val pool = LocalPortAvailability.bindablePortPairs(bindHost, possiblePorts, PROBE_HTTP_PORT_OFFSET)
            val candidates = known.take(min(width, pool.size))
            val cooling = candidates.count { (memory[it]?.cooldownLeft(nowMs) ?: 0L) > 0L }
            if (cooling > 0) LogRepository.i("[Scout] $cooling edge(s) in cooldown at the end of this wave (left out unless nothing else answers)")
            if (candidates.isEmpty()) return emptyList()

            // Finished cores are either returned to the caller for adoption/standby or released on cancellation.
            // A successful early candidate ends the wave and cancels the other handshakes/downloads promptly.
            val finished = java.util.concurrent.CopyOnWriteArrayList<Probe>()
            try {
                coroutineScope {
                    val window = Semaphore(parallel)
                    val resultsChannel = Channel<Probe>(Channel.UNLIMITED)
                    val stop = java.util.concurrent.atomic.AtomicBoolean(false)
                    val workers = candidates.mapIndexed { i, c ->
                        launch {
                            window.withPermit {
                                if (stop.get()) return@withPermit
                                val port = pool[i % pool.size]
                                val httpPort = port + PROBE_HTTP_PORT_OFFSET
                                livePorts += port
                                activeProbePorts += port
                                activeProbePorts += httpPort
                                var probeFinished = false
                                try {
                                    val probe = probeCandidate(
                                        cfg,
                                        c,
                                        port,
                                        bindHost,
                                        bytes,
                                        PROBE_TIMEOUT_MS,
                                        windowNs = LIVE_WINDOW_NS,
                                        gate = gate,
                                        measurementBudgetMs = measurementBudgetMs,
                                        callTimeoutSec = callTimeoutSec,
                                        maxDownloadRequests = candidateDownloadRequestLimit(metered),
                                        // Recovery callers may lower this to one only after the live route is confirmed
                                        // unsuitable; ordinary handoffs and standby candidates retain two-sample proof.
                                        minimumThroughputSamples = minimumThroughputSamples,
                                    )
                                    finished += probe
                                    probeFinished = true
                                    resultsChannel.send(probe)
                                } finally {
                                    activeProbePorts -= port
                                    activeProbePorts -= httpPort
                                    if (!probeFinished) livePorts -= port
                                }
                            }
                        }
                    }
                    try {
                        var received = 0
                        while (received < candidates.size && !stop.get()) {
                            val probe = resultsChannel.receive()
                            received += 1
                            if (probe.candidate.ok && stopWhenUseful(probe.candidate)) {
                                stop.set(true)
                                workers.forEach { if (it.isActive) it.cancel() }
                            }
                        }
                        workers.forEach { it.join() }
                        finished.toList()
                    } finally {
                        resultsChannel.close()
                    }
                }
            } catch (e: Throwable) {
                finished.forEach { release(it) }
                throw e
            }
            return finished.toList()
        }

        // ---- the agent: senses the live link every tick, searches on its own the moment the link fades, and on schedule
        var ticks = 0
        var silentStreak = 0
        var ewma = -1f
        var slowUserTrafficStreak = 0
        var lastSlowUserSearchAt = 0L
        // The RTT trend's cooldown is measured from any comparison wave, not just a trend-triggered one.
        var lastPathSearchAt = 0L
        // After a search that replaced nothing, a link that is still faded is looked at again after this long (not
        // every three ticks): the edges are the same carrier's, and a wave a minute would be the contention itself.
        var cooldownUntil = 0L
        var netWaitLogged = false
        // True once the baseline's round trip came from a live sample (see the re-measurement in the tick).
        var baselineLive = false
        val rttHistory = ArrayList<Int>(8)
        var liveSamples = 1
        // The edge the host reported last tick: a change means the link moved under the agent.
        var hostEdge: String? = null

        fun recordSample(rtt: Int, kbps: Int = -1) {
            history += ScoutSample(System.currentTimeMillis(), rtt, kbps)
            while (history.size > HISTORY_MAX) history.removeAt(0)
        }

        while (running && host.sessionLive()) {
            // A re-check asked from outside wakes the tick at once instead of at the next 10 s boundary (1.18.6
            // device log: the link died at 00:28:52, the agent learned of it from its own third silent tick at 00:30:05).
            val woke = withTimeoutOrNull(AGENT_TICK_MS) { recheckSignal.receive() } != null
            if (!running || !host.sessionLive()) break
            val cfg = host.sessionConfig()
            // The link may have moved under the agent (the heartbeat's move to the warm standby, an in-app reconnect):
            // the edge in use now is the truth, whatever the agent last searched for — its log and its baseline follow.
            host.activeEdge()?.let { edgeNow ->
                val edgeKey = ScoutRoutePlanner.routeKey(edgeNow)
                if (edgeKey != hostEdge) {
                    hostEdge = edgeKey
                    if (active == null || edgeKey != active?.let(ScoutRoutePlanner::routeKey)) {
                        LogRepository.i("[Agent] the link in use is now ${edgeNow.label} ${edgeNow.endpoint} -> following it")
                        active = edgeNow.copy(isCurrent = true)
                        current = active
                        baseline = active
                        baselineLive = false
                        silentStreak = 0
                        rttHistory.clear()
                        ticks = 0
                    }
                }
            }
            // Busy while the user downloads or a dashboard measurement is on the radio: a probe or a live sample next
            // to another download reads the other one's share (1.17.1: the chain's throughput measured while the
            // exit lookup and two speed tests ran).
            // Passive throughput is an actual app-flow signal, not a new speed test: if an active download stays
            // below 500 kbit/s for two ticks, ask for a measured replacement. Idle sessions still do no extra work.
            val userDownloadBps = host.userDownloadBps().coerceAtLeast(0L)
            val slowUserTraffic = LinkJudgement.userDownloadIsSlow(userDownloadBps)
            slowUserTrafficStreak = if (!weak && slowUserTraffic) slowUserTrafficStreak + 1 else 0
            if (userDownloadBps >= LinkJudgement.LOW_TRAFFIC_MAX_BPS) lastSlowUserSearchAt = 0L
            val busy = userDownloadBps > USER_ACTIVE_BPS || Bridge.fastestMeasuring.value
            if (!woke) ticks += 1
            val requestAtStart = recheckNow

            // 1. Sense: one tiny request through the user's own port. A queued recovery already has a fresh signal
            //    from the heartbeat/mux, so do not add another long serial timeout before candidate probes can start.
            //    The regular watchdog uses one bounded attempt; a fresh connection is tried on the next tick if needed.
            val rtt = if (busy || requestAtStart) -2 else runCatching {
                LinkProbe.ping(
                    linkPort(),
                    "agent",
                    LinkJudgement.heartbeatTimeoutSec(liveRtt),
                    retryOnFailure = false,
                )
            }.getOrDefault(-1)
            if (rtt >= 0) {
                liveRtt = rtt
                silentStreak = 0
                // The small request answering does not prove a throughput measurement recovered. Keep the notice
                // up while the last measured path is still weak; controller also ignores slow replies.
                if (!weak) host.linkAnswering(rtt)
                ewma = if (ewma < 0) rtt.toFloat() else ewma * 0.7f + rtt * 0.3f
                if (rtt > 0) {
                    rttHistory += rtt
                    while (rttHistory.size > 8) rttHistory.removeAt(0)
                } else {
                    rttHistory.clear()
                }
                liveSamples = min(liveSamples + 1, 3)
                recordSample(rtt)
            } else {
                // Trend eligibility means several consecutive fresh, idle samples. A busy interval, timeout, or
                // queued heartbeat breaks that run; never combine old RTTs across a long traffic/probe gap.
                rttHistory.clear()
                if (rtt == -1) silentStreak += 1
            }
            // The baseline is the link's own first answer through the path the session uses (the session core, the
            // same port every later check asks). The probe core's figure was measured on another port with nothing
            // else on the radio; taken as the baseline it made a healthy link read "slow x5" a minute after every
            // connect (1.17.1: locked on 201 ms, "1041 ms, 1160 kb/s" live). So the baseline's round trip is the
            // first live sample; the probe's score stays as the edge's prior (what it delivered when probed).
            val firstBaseline = baseline
            if (rtt >= 0 && firstBaseline != null && firstBaseline.ok && !baselineLive) {
                baseline = firstBaseline.copy(latencyMs = rtt, samples = firstBaseline.samples, score = LinkProbe.score(rtt, firstBaseline.kbps))
                LogRepository.i("[Agent] baseline for ${firstBaseline.label} ${firstBaseline.endpoint} re-measured on the live path: $rtt ms (probe core said ${firstBaseline.latencyMs} ms)")
            }
            baselineLive = baselineLive || rtt >= 0
            if (rtt >= 0 && (firstBaseline == null || !firstBaseline.ok)) {
                val edge = active ?: host.activeEdge()
                if (edge != null) {
                    baseline = edge.copy(latencyMs = rtt, kbps = -1, score = LinkProbe.score(rtt, -1), ok = true)
                    active = baseline?.copy(isCurrent = true)
                    current = active
                }
            }
            val silent = recheckSilent || (!busy && silentStreak >= AGENT_SILENT_TICKS)
            // One slow sample never moves a live tunnel. The heartbeat requests a search after sustained slow replies;
            // a measured weak path is replaced only if a verified candidate clears the speed and quality margins.
            val fadedNow = silent
            var signal = -1
            var why: String? = null
            if (silent) {
                signal = LinkIntelligence.SIGNAL_SILENT
                why = "silent"
            } else if (LinkJudgement.slowUserDownloadRequiresSearch(slowUserTrafficStreak) &&
                (lastSlowUserSearchAt == 0L || System.currentTimeMillis() - lastSlowUserSearchAt >= LinkJudgement.LOW_TRAFFIC_RECHECK_COOLDOWN_MS)) {
                signal = LinkIntelligence.SIGNAL_THROUGHPUT
                why = "throughput"
                slowUserTrafficStreak = 0
                lastSlowUserSearchAt = System.currentTimeMillis()
                host.linkFaded("agent: the user's measured download stayed under ${LinkJudgement.LOW_TRAFFIC_MAX_BPS * 8 / 1000} kbit/s for ${LinkJudgement.LOW_TRAFFIC_STREAK_REQUIRED} checks")
            }
            val whyDetail = if (why == "silent") "silent for ${silentStreak * AGENT_TICK_MS / 1000}s" else ""
            if (silent) host.linkFaded("agent: $whyDetail", silent = true)
            // A rising RTT can be the first sign of a route fading, well before the absolute 1.5 s alarm. Only use
            // fresh idle-path samples and require a material baseline-relative rise plus a positive multi-sample slope.
            val trendNowMs = System.currentTimeMillis()
            val trendElapsedMs = if (lastPathSearchAt == 0L) Long.MAX_VALUE else trendNowMs - lastPathSearchAt
            val trendSlope = LinkIntelligence.trend(rttHistory)
            val trendDegraded = !busy && rtt >= 0 && LinkJudgement.risingRttRequiresSearch(
                baselineRttMs = baseline?.latencyMs ?: -1,
                currentRttMs = rtt,
                slopeMsPerTick = trendSlope,
                samples = rttHistory.count { it > 0 },
                elapsedSinceLastSearchMs = trendElapsedMs,
            )
            if (trendDegraded) {
                if (signal < 0) {
                    signal = LinkIntelligence.SIGNAL_TREND
                    why = "rising RTT"
                    host.linkFaded("agent: RTT rose from ${baseline?.latencyMs ?: -1}ms to ${rtt}ms (trend ${trendSlope.toInt()}ms/tick)")
                }
            }

            // 3. Decide: on schedule (30 min / 1 h), when asked (the heartbeat saw the link stall — a death the agent
            //    did not see coming, which it learns from), or when faded (after the cooldown of the previous search).
            // On schedule only with the 30 min / 1 h option on (a recovery scout of a session without it searches when asked only).
            val scheduled = cfg.bestConnectionEnabled && ticks * AGENT_TICK_MS / 1000 >= intervalSec
            val asked = recheckNow
            val urgentRequest = recheckUrgent
            val optimizeSearch = turboOptimizationPending && asked
            // No underlying network: a search now would only raise probe cores that fail on "Network is
            // unreachable" (1.17.4 log: a probe core retried its pinned edge every 2 s from 17:59 to 18:01).
            // The request stays queued; the first tick with a network runs it.
            if (!networkUp()) {
                if (!netWaitLogged) {
                    LogRepository.i("[Scout] no network right now -> the re-search waits for the network")
                    netWaitLogged = true
                }
                Bridge.scoutCountdown.value = 0
                publish(state(ScoutPhase.KEEPING, 0))
                continue
            }
            netWaitLogged = false
            val nowMs = System.currentTimeMillis()
            val cooledDown = nowMs >= cooldownUntil
            val weakRetry = weak && cooledDown
            if (!((fadedNow && cooledDown) || weakRetry || scheduled || asked || trendDegraded)) {
                val nextLookSec = if (weak || fadedNow) ((cooldownUntil - nowMs).coerceAtLeast(0L) / 1000L).toInt()
                    else intervalSec - (ticks * AGENT_TICK_MS / 1000L).toInt()
                Bridge.scoutCountdown.value = nextLookSec
                publish(state(ScoutPhase.KEEPING, nextLookSec))
                continue
            }
            // A healthy-path scan yields for as long as real traffic is active: even startup Turbo optimization is
            // background work, not a reason to contend with a download. Degraded/silent recovery is urgent, but uses
            // one small probe at a time while the user is busy.
            val urgent = silent || weak || urgentRequest || signal >= 0
            if (!urgent && busy) {
                Bridge.scoutCountdown.value = 0
                publish(state(ScoutPhase.KEEPING, 0))
                continue
            }
            recheckNow = false
            recheckUrgent = false
            recheckSilent = false
            reason = why ?: if (asked) "heartbeat" else if (weak) "slow" else "scheduled"
            searches += 1
            val comparisonStartedAt = System.currentTimeMillis()
            lastPathSearchAt = comparisonStartedAt
            cooldownUntil = comparisonStartedAt + AGENT_COOLDOWN_MS
            // A failed search reports NONE_FOUND. When its bounded retry starts, make that transition visible again;
            // keep BRIDGED intact because it also tells the user which configured backup is carrying traffic.
            if ((silent || weak) && Bridge.linkNotice.value.kind == LinkNoticeKind.NONE_FOUND) {
                Bridge.linkNotice.value = LinkNotice(
                    LinkNoticeKind.SEARCHING,
                    active?.endpoint ?: host.activeEdge()?.endpoint.orEmpty(),
                    System.currentTimeMillis(),
                )
            }
            val whyLog = if (whyDetail.isNotEmpty()) "$why ($whyDetail)" else reason
            LogRepository.i(
                "[Agent] re-search: $whyLog (live rtt=${if (liveRtt >= 0) "${liveRtt}ms" else "—"}, user ${if (busy) "downloading" else "idle"}, " +
                    "last check ${ticks * AGENT_TICK_MS / 1000}s ago, level $level)",
            )

            val bytes = if (busy) LIVE_BYTES_BUSY else liveBytes(metered)
            val measureBudgetMs = if (cfg.upstreamProxyEnabled) LIVE_CHAIN_MEASURE_BUDGET_MS else LIVE_MEASURE_BUDGET_MS
            val callTimeoutSec = if (cfg.upstreamProxyEnabled) LIVE_CHAIN_PROBE_CALL_TIMEOUT_SEC else LIVE_PROBE_CALL_TIMEOUT_SEC

            // The link in use, measured with a short bounded sample. When a real app download is active, its own
            // throughput is the measurement; never launch another download against it.
            val prev = active
            val fallback = prev ?: host.activeEdge() ?: ScoutRoutePlanner.currentCandidate(cfg).copy(label = "Current link")
            val currentFromTrafficKbps = (userDownloadBps * 8L / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val now = when {
                silent -> fallback.copy(ok = false, isCurrent = true)
                busy && currentFromTrafficKbps > 0 -> {
                    val currentRtt = liveRtt.takeIf { it >= 0 } ?: fallback.latencyMs
                    if (currentRtt >= 0) {
                        fallback.copy(
                            latencyMs = currentRtt,
                            kbps = currentFromTrafficKbps,
                            score = LinkProbe.score(currentRtt, currentFromTrafficKbps),
                            ok = true,
                            isCurrent = true,
                            samples = max(liveSamples, 1),
                            throughputSamples = 0,
                        )
                    } else {
                        fallback.copy(
                            latencyMs = -1,
                            kbps = currentFromTrafficKbps,
                            score = 0f,
                            ok = false,
                            isCurrent = true,
                            samples = 0,
                            throughputSamples = 0,
                        )
                    }
                }
                busy -> fallback.copy(isCurrent = true)
                else -> {
                    val timed = withTimeoutOrNull(measureBudgetMs) {
                        measureCurrent(cfg, linkPort(), bytes, active, windowNs = LIVE_WINDOW_NS, callTimeoutSec = callTimeoutSec)
                    }
                    timed?.copy(isCurrent = true) ?: run {
                        LogRepository.w("[Agent] live-link measurement exceeded ${measureBudgetMs / 1000}s -> testing candidates without waiting for another long timeout")
                        fallback.copy(
                            latencyMs = -1,
                            kbps = -1,
                            score = 0f,
                            ok = false,
                            isCurrent = true,
                            samples = 0,
                            throughputSamples = 0,
                        )
                    }
                }
            }
            current = now
            val activeNow = prev?.copy(
                latencyMs = now.latencyMs,
                kbps = now.kbps,
                score = now.score,
                ok = now.ok,
                isCurrent = true,
                samples = if (silent) prev.samples else now.samples,
                throughputSamples = if (silent) prev.throughputSamples else now.throughputSamples,
            ) ?: now
            active = activeNow
            // The share test needs a baseline measured on the live path (its throughput too): against the probe core's
            // idle-radio score every live sample read "faded" a minute after each switch (1.17.3: 54 % vs 84 %).
            // The link's own measurement decides whether it may be left. Dead by the agent's count (two silent
            // checks), or the heartbeat saw it stall twice and this measurement agrees: it failed, or shows a link
            // that cannot serve the user. 1.18.10 device log: the link answered a small request now and then
            // (996-2739 ms), carried almost nothing for three minutes, and every search kept it because it was not
            // silent by the agent's count - the notice said "speed drop, looking for a stronger road" and nothing moved.
            val liveWeak = LinkJudgement.weak(now.latencyMs, now.kbps)
            // One download may be enough to recover a silent or measured-weak route. A timeout or incomplete live
            // measurement is only uncertainty, so it keeps the normal two-download handoff requirement.
            val singleSampleRecovery = LinkJudgement.singleSampleRecoveryAllowed(
                silent = silent,
                currentMeasurementAnswered = now.ok,
                latencyMs = now.latencyMs,
                kbps = now.kbps,
            )
            val replaceable = LinkJudgement.replaceable(
                silent = silent,
                searchAuthorized = asked || weakRetry || scheduled || trendDegraded,
                linkMeasuredWeak = liveWeak || trendDegraded,
            )
            val selectedPsiphonChain = cfg.isPsiphonChainSelected()
            val shouldTryPsiphonFallback = LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = silent,
                // A latency trend may compare direct alternatives, but alone is not permission to bypass the
                // configured chain with Psiphon-direct fallback.
                replaceable = replaceable && (silent || liveWeak),
                selectedPsiphonChain = selectedPsiphonChain,
                dualLayerEnabled = cfg.dualLayer,
                smartChainEgress = cfg.smartChainEgress,
                lastResortFallback = cfg.lastResortFallback,
            )
            val faded = fadedNow || liveWeak
            weak = faded
            if (liveWeak && signal < 0) signal = LinkIntelligence.SIGNAL_SLOW
            if (asked && why == null && !liveWeak) tuning.missed(LinkIntelligence.SIGNAL_SILENT)
            if (signal >= 0) tuning.fired(signal)
            if (liveWeak && why == null) reason = "slow"
            // The ladder: light (2 edges, one core) → normal (4, two cores) → wide (6, two cores); one core at a
            // time whenever the user is downloading. A scheduled look of a healthy link is always light.
            val width = when {
                !faded -> LIVE_WIDTH_LIGHT
                level >= 2 -> LIVE_WIDTH_DEGRADED
                else -> LIVE_WIDTH
            }
            // Preserve the existing probe priority, then apply OS resource constraints as a separate cap. Recovery
            // still runs in power-save/thermal-limited states, but only one candidate core is raised at a time.
            val requestedParallel = when {
                // Recovery is time-critical: race two tiny probes even while the user or Psiphon is active.
                replaceable -> LIVE_PARALLEL
                // Healthy background checks remain serial so they do not compete with the live route.
                busy || host.chainUp() -> LIVE_PARALLEL_BUSY
                optimizeSearch -> LIVE_PARALLEL
                width <= LIVE_WIDTH_LIGHT -> 1
                else -> LIVE_PARALLEL
            }
            val resourceConstraints = readDeviceConstraints()
            val parallel = ScoutResourcePolicy.liveParallelism(requestedParallel, resourceConstraints)
            val curSamples = if (silent) liveSamples else max(liveSamples, now.samples)
            val liveRttStats = ConnectionQualityDiagnostics.summarizeRtts(rttHistory)
            val comparisonReason = when {
                silent -> "silent"
                signal == LinkIntelligence.SIGNAL_THROUGHPUT -> "throughput"
                signal == LinkIntelligence.SIGNAL_TREND -> "rising_rtt"
                liveWeak -> "slow"
                optimizeSearch -> "turbo_optimize"
                scheduled -> "scheduled"
                asked -> "heartbeat"
                else -> "recovery"
            }
            ConnectionQualityDiagnostics.log(
                "comparison_started",
                "mode" to "live",
                "reason" to comparisonReason,
                "signal" to comparisonReason,
                "current_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                "current_rtt_ms" to activeNow.latencyMs,
                "current_kbps" to activeNow.kbps,
                "current_rtt_samples" to curSamples,
                "current_throughput_samples" to activeNow.throughputSamples,
                "current_rtt_sample_count" to liveRttStats.sampleCount,
                "current_rtt_p50_ms" to (liveRttStats.p50Ms ?: -1),
                "current_rtt_p90_ms" to (liveRttStats.p90Ms ?: -1),
                "chain_up" to host.chainUp(),
                "single_sample_recovery" to singleSampleRecovery,
                "candidate_min_throughput_samples" to LinkIntelligence.handoffMinimumThroughputSamples(singleSampleRecovery),
                "fallback_eligible" to shouldTryPsiphonFallback,
                "width" to width,
                "parallel_requested" to requestedParallel,
                "parallel" to parallel,
                "power_save" to resourceConstraints.powerSaveMode,
                "thermal_limited" to resourceConstraints.thermalLimited,
            )
            LogRepository.i(
                "[Agent] check: ${activeNow.label} ${activeNow.endpoint} ${activeNow.latencyMs} ms (smoothed ${ewma.toInt()} ms, trend ${LinkIntelligence.trend(rttHistory).toInt()} ms/tick) ${activeNow.kbps} kb/s " +
                    "score=${(activeNow.score * 100).toInt()}%" +
                    (if (faded) " -> faded" else if (trendDegraded) " -> rising RTT" else " -> healthy") +
                    (host.flowsSummary().takeIf { it.isNotEmpty() }?.let { " | mux since up: $it" } ?: "") +
                    (if (host.chainUp()) " | chain up" else ""),
            )
            publish(state(ScoutPhase.KEEPING, intervalSec))

            // A degraded path switches to the first measured route that clears the safety margin; the rest of the
            // wave is cancelled. Turbo's one post-connect optimization pass compares the whole light wave before
            // moving from an already-usable path, and still requires a clear gain (LinkIntelligence.decide).
            fun judge(c: ScoutCandidate): Boolean {
                if (!c.ok) return false
                if (!replaceable && !optimizeSearch) return false
                if (replaceable && !silent && !trendDegraded && !LinkJudgement.candidateCanReplaceWeakLink(activeNow.kbps, c.latencyMs, c.kbps)) {
                    ConnectionQualityDiagnostics.log(
                        "candidate_decision",
                        "mode" to "live",
                        "reason" to comparisonReason,
                        "current_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                        "candidate_family" to ConnectionQualityDiagnostics.routeFamily(c),
                        "current_rtt_ms" to activeNow.latencyMs,
                        "candidate_rtt_ms" to c.latencyMs,
                        "current_kbps" to activeNow.kbps,
                        "candidate_kbps" to c.kbps,
                        "candidate_rtt_samples" to c.samples,
                        "candidate_throughput_samples" to c.throughputSamples,
                        "decision" to "keep",
                        "reason_code" to "weak_link_floor",
                    )
                    LogRepository.i("[Agent] judge ${c.label} ${c.endpoint}: ${c.latencyMs}ms/${c.kbps}kb/s does not clear the weak-link floor (current ${activeNow.latencyMs}ms/${activeNow.kbps}kb/s) -> not switched")
                    return false
                }
                val rel = memory[c]?.reliability ?: 0.5f
                val d = LinkIntelligence.decide(
                    current = activeNow,
                    currentSamples = curSamples,
                    best = c,
                    bestSamples = c.samples,
                    bestReliability = rel,
                    faded = faded || trendDegraded,
                    busy = busy,
                    chainUp = host.chainUp(),
                    allowSingleSampleRecovery = singleSampleRecovery,
                )
                ConnectionQualityDiagnostics.log(
                    "candidate_decision",
                    "mode" to "live",
                    "reason" to comparisonReason,
                    "current_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                    "candidate_family" to ConnectionQualityDiagnostics.routeFamily(c),
                    "current_rtt_ms" to activeNow.latencyMs,
                    "candidate_rtt_ms" to c.latencyMs,
                    "current_kbps" to activeNow.kbps,
                    "candidate_kbps" to c.kbps,
                    "current_rtt_samples" to curSamples,
                    "current_throughput_samples" to activeNow.throughputSamples,
                    "candidate_rtt_samples" to c.samples,
                    "candidate_throughput_samples" to c.throughputSamples,
                    "single_sample_recovery" to singleSampleRecovery,
                    "required_throughput_samples" to LinkIntelligence.handoffMinimumThroughputSamples(singleSampleRecovery),
                    "reliability_pct" to (rel * 100f).toInt(),
                    "decision" to if (d.switch) "switch" else "keep",
                    "reason_code" to ConnectionQualityDiagnostics.decisionReasonCode(d.reason),
                )
                LogRepository.i("[Agent] judge ${c.label} ${c.endpoint}: score=${(c.score * 100).toInt()}% samples=${c.samples} reliability=${"%.2f".format(rel)} -> ${d.explain}")
                return d.switch
            }
            // A download is only paid for an edge whose round trip could still win: the live link's own, with room.
            val gateRtt = if (activeNow.ok && activeNow.latencyMs > 0) maxOf((activeNow.latencyMs * 1.6f).toInt(), 600) else Int.MAX_VALUE
            val gate: suspend (Int) -> Boolean = { best -> best <= gateRtt }
            suspend fun wave(excluded: Set<String>, w: Int, p: Int): List<Probe> = probeWave(
                cfg = cfg,
                excluded = excluded,
                width = w,
                parallel = p,
                bytes = bytes,
                gate = gate,
                measurementBudgetMs = measureBudgetMs,
                callTimeoutSec = callTimeoutSec,
                minimumThroughputSamples = LinkIntelligence.handoffMinimumThroughputSamples(singleSampleRecovery),
                stopWhenUseful = { candidate ->
                    replaceable && judge(candidate) && LinkJudgement.decisiveRecoveryCandidate(
                        candidate.latencyMs,
                        candidate.kbps,
                        candidate.score,
                    )
                },
            )

            // 4. Search: one wave; a faded link that nothing beat gets a second, wider wave (the first wave's cores
            //    are gone by then, so their ports and the phone's radios are free for it).
            val probed = HashSet<String>()
            probed += ScoutRoutePlanner.routeKey(activeNow)
            var probes = wave(probed, width, parallel)
            probed += probes.map { ScoutRoutePlanner.routeKey(it.candidate) }
            val measured = probes.map { it.candidate }.toMutableList()
            for (p in probes) memory.record(p.candidate)
            var ranked = probes.filter { LinkIntelligence.isPromotionEligible(it.candidate) }
                .sortedByDescending { LinkIntelligence.utility(it.candidate.score, it.candidate.samples, memory[it.candidate]?.reliability ?: 0.5f) }
            // Keep a runner-up warm for a recovery switch. During Turbo optimization the best is eligible to replace
            // the current route, so the next-best is the standby; on an ordinary healthy scheduled look, the best
            // measured route itself is the standby.
            val switchEligible = replaceable || optimizeSearch
            // A retained core can become an automatic fallback, so do not keep it unless independent downloads
            // confirmed the speed measurement; this count is separate from candidate.samples (latency requests).
            val standbyRanked = ranked.filter { LinkIntelligence.isSafeHandoffEligible(it.candidate) }
            val standbyPick = standbyRanked.getOrNull(if (switchEligible) 1 else 0)
            warmStandby?.let { if (it !== standbyPick) release(it) }
            warmStandby = standbyPick
            ranked = ranked.filter { it !== standbyPick }
            var pick = pickVerified(ranked, { judge(it) }) { release(it) }
            if (pick == null && switchEligible) {
                // A candidate that did not clear the switch margin stays warm as an emergency road; Turbo's initial
                // pass uses the same rule when the current route is already usable. Do not throw away the best core.
                val fallback = ranked.firstOrNull {
                    LinkIntelligence.isSafeHandoffEligible(it.candidate) && LinkProbe.portOpen(it.port)
                }
                if (fallback != null && fallback !== warmStandby) {
                    warmStandby?.let { release(it) }
                    warmStandby = fallback
                    LogRepository.i("[Agent] the best measured edge ${fallback.candidate.endpoint} did not clear the switch margin -> keeping it warm in case the current path degrades")
                }
            }
            if (pick == null && replaceable && level < 2) {
                probes.filter { it !== warmStandby }.forEach { release(it) }
                val second = wave(probed, LIVE_WIDTH_DEGRADED, parallel)
                probed += second.map { ScoutRoutePlanner.routeKey(it.candidate) }
                measured += second.map { it.candidate }
                for (p in second) memory.record(p.candidate)
                probes = second
                ranked = second.filter { LinkIntelligence.isPromotionEligible(it.candidate) }
                    .sortedByDescending { LinkIntelligence.utility(it.candidate.score, it.candidate.samples, memory[it.candidate]?.reliability ?: 0.5f) }
                pick = pickVerified(ranked, { judge(it) }) { release(it) }
            }
            // Background probes never become the session unless they win: the rest is released now.
            for (p in probes) {
                if (p !== pick?.second && p !== warmStandby) release(p)
            }
            results = mergeResults(results, measured)

            if (pick == null) {
                if (optimizeSearch) turboOptimizationPending = false
                val nextLookSec = if (faded) LinkJudgement.fadedRetrySeconds(++fadedRetries) else intervalSec
                if (faded) cooldownUntil = System.currentTimeMillis() + nextLookSec * 1000L
                LogRepository.i(
                    if (silent) "[Agent] re-search: the link in use (${activeNow.label} ${activeNow.endpoint}) is silent and no measured edge answered " +
                        "(${probes.size} edges) -> keeping it for now; next look in ${nextLookSec}s"
                    else if (trendDegraded && !liveWeak) "[Agent] rising-RTT comparison: no measured candidate cleared the switch margin " +
                        "(${probes.size} edge(s) tried) -> keeping ${activeNow.endpoint}; next look in ${nextLookSec}s"
                    else if (replaceable) "[Agent] re-search: the link in use (${activeNow.label} ${activeNow.endpoint}) is weak (${activeNow.latencyMs} ms, ${activeNow.kbps} kb/s) " +
                        "and no measured edge that can serve the user answered (${probes.size} edge(s) tried) -> keeping it; next look in ${nextLookSec}s"
                    else if (activeNow.latencyMs < 0) "[Agent] re-search: the link in use (${activeNow.label} ${activeNow.endpoint}) did not finish this check's measurement and no other edge measured better " +
                        "(${probes.size} edge(s) tried) -> keeping it; next look in ${nextLookSec}s"
                    else "[Agent] re-search: the link in use (${activeNow.label} ${activeNow.endpoint} ${activeNow.latencyMs} ms) still answers -> keeping it " +
                        "(a faster edge only becomes the warm standby: ${warmStandby?.candidate?.endpoint ?: "none"}); next look in ${nextLookSec}s",
                )
                // A fallback may only restore the explicitly selected Psiphon path. A silent core can use the
                // emergency switch when enabled; moving away from an answering-but-weak core additionally requires
                // smart-chain egress. The controller checks dual-layer and last-resort settings again before acting.
                if ((silent || liveWeak) && replaceable && selectedPsiphonChain && !shouldTryPsiphonFallback) {
                    val reason = when {
                        !cfg.dualLayer -> "dual-layer recovery is disabled (strict mode)"
                        !cfg.lastResortFallback -> "automatic last-resort fallback is disabled"
                        !silent && !cfg.smartChainEgress -> "smart-chain egress is disabled for a weak-but-answering path"
                        else -> "the configured Psiphon chain is not eligible"
                    }
                    LogRepository.i("[Agent] Psiphon direct fallback not started: $reason")
                }
                var fallbackStarted = false
                if (shouldTryPsiphonFallback && host.chainFallback()) {
                    fallbackStarted = true
                    reason = "chain"
                    LogRepository.i("[Agent] no measured direct route can replace the silent/weak path -> the configured Psiphon chain was raised for this session")
                } else if (silent) {
                    if (Bridge.linkNotice.value.kind != LinkNoticeKind.BRIDGED &&
                        Bridge.linkNotice.value.kind != LinkNoticeKind.PSIPHON_RETRYING
                    ) {
                        Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE_FOUND, activeNow.endpoint, System.currentTimeMillis())
                    }
                } else if (trendDegraded && !liveWeak) {
                    if (Bridge.linkNotice.value.kind != LinkNoticeKind.BRIDGED &&
                        Bridge.linkNotice.value.kind != LinkNoticeKind.PSIPHON_RETRYING
                    ) {
                        Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE_FOUND, activeNow.endpoint, System.currentTimeMillis())
                    }
                    LogRepository.i("[Agent] rising-RTT comparison found no measured route with enough gain -> staying on ${activeNow.endpoint}")
                } else if (replaceable) {
                    // The heartbeat saw the link stall and nothing measured better: say so instead of leaving a
                    // "searching" notice after the attempt ends. Keep an active backup/retry notice if one is carrying
                    // the user meanwhile.
                    if (Bridge.linkNotice.value.kind != LinkNoticeKind.BRIDGED &&
                        Bridge.linkNotice.value.kind != LinkNoticeKind.PSIPHON_RETRYING
                    ) {
                        Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE_FOUND, activeNow.endpoint, System.currentTimeMillis())
                    }
                    LogRepository.i("[Agent] the link in use is weak and no measured edge is better -> the user is told; next look in ${nextLookSec}s")
                }
                ConnectionQualityDiagnostics.logSearch(
                    event = "comparison_result",
                    mode = "live",
                    reason = comparisonReason,
                    outcome = if (fallbackStarted) "fallback_started" else "kept_current",
                    elapsedMs = System.currentTimeMillis() - comparisonStartedAt,
                    candidateLimit = width,
                    candidates = measured,
                    extraFields = listOf(
                        "current_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                        "current_rtt_ms" to activeNow.latencyMs,
                        "current_kbps" to activeNow.kbps,
                        "current_rtt_samples" to curSamples,
                        "current_throughput_samples" to activeNow.throughputSamples,
                        "current_rtt_sample_count" to liveRttStats.sampleCount,
                        "current_rtt_p50_ms" to (liveRttStats.p50Ms ?: -1),
                        "current_rtt_p90_ms" to (liveRttStats.p90Ms ?: -1),
                        "chain_up" to host.chainUp(),
                        "fallback_eligible" to shouldTryPsiphonFallback,
                        "fallback_started" to fallbackStarted,
                        "parallel_requested" to requestedParallel,
                        "parallel" to parallel,
                        "power_save" to resourceConstraints.powerSaveMode,
                        "thermal_limited" to resourceConstraints.thermalLimited,
                    ),
                )
                if (signal >= 0) tuning.outcome(signal, switched = false)
                // Still faded after a search that replaced nothing: the next one is wider, with only the configured chain as backup.
                if (faded) level = min(level + 1, 2) else fadedRetries = 0
                // The link as it measures now is the new reference: a further RTT rise, throughput drop, or weak
                // absolute score flags the next check, so one bad stretch does not turn every later check into a search.
                baseline = activeNow
                ticks = 0
                silentStreak = 0
                rttHistory.clear()
                LinkIntelligence.save(context, memory, tuning)
                publish(state(ScoutPhase.KEEPING, nextLookSec))
                continue
            }
            val found = pick!!
            val winner = found.first
            val liveProbe = found.second
            ConnectionQualityDiagnostics.logSearch(
                event = "comparison_result",
                mode = "live",
                reason = comparisonReason,
                outcome = "switch_candidate",
                elapsedMs = System.currentTimeMillis() - comparisonStartedAt,
                candidateLimit = width,
                candidates = measured,
                winner = winner,
                extraFields = listOf(
                    "current_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                    "current_rtt_ms" to activeNow.latencyMs,
                    "current_kbps" to activeNow.kbps,
                    "current_rtt_samples" to curSamples,
                    "current_throughput_samples" to activeNow.throughputSamples,
                    "current_rtt_sample_count" to liveRttStats.sampleCount,
                    "current_rtt_p50_ms" to (liveRttStats.p50Ms ?: -1),
                    "current_rtt_p90_ms" to (liveRttStats.p90Ms ?: -1),
                    "chain_up" to host.chainUp(),
                    "parallel_requested" to requestedParallel,
                    "parallel" to parallel,
                    "power_save" to resourceConstraints.powerSaveMode,
                    "thermal_limited" to resourceConstraints.thermalLimited,
                ),
            )
            publish(state(ScoutPhase.SWITCHING, 0, switchingTo = winner))
            val live = LiveCore(liveProbe.runner, liveProbe.candidate, liveProbe.cfg, liveProbe.port, liveProbe.httpPort)
            livePorts -= liveProbe.port
            val switchStartedAt = System.currentTimeMillis()
            ConnectionQualityDiagnostics.log(
                "route_switch_started",
                "reason" to comparisonReason,
                "old_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                "new_family" to ConnectionQualityDiagnostics.routeFamily(winner),
                "current_rtt_ms" to activeNow.latencyMs,
                "candidate_rtt_ms" to winner.latencyMs,
                "current_kbps" to activeNow.kbps,
                "candidate_kbps" to winner.kbps,
                "candidate_rtt_samples" to winner.samples,
                "candidate_throughput_samples" to winner.throughputSamples,
                "chain_up" to host.chainUp(),
            )
            val ok = try {
                host.switchTo(winner, live)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Agent] switch error: ${e.localizedMessage}")
                runCatching { live.runner.release() }
                false
            }
            ConnectionQualityDiagnostics.log(
                "route_switch_result",
                "reason" to comparisonReason,
                "outcome" to if (ok) "switched" else "rejected",
                "elapsed_ms" to (System.currentTimeMillis() - switchStartedAt).coerceAtLeast(0L),
                "old_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                "new_family" to ConnectionQualityDiagnostics.routeFamily(winner),
                "current_rtt_ms" to activeNow.latencyMs,
                "candidate_rtt_ms" to winner.latencyMs,
                "current_kbps" to activeNow.kbps,
                "candidate_kbps" to winner.kbps,
                "candidate_rtt_samples" to winner.samples,
                "candidate_throughput_samples" to winner.throughputSamples,
                "chain_up" to host.chainUp(),
            )
            if (ok) {
                switches += 1
                Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.REPLACED, "${winner.label} ${winner.endpoint}", System.currentTimeMillis())
                active = winner.copy(isCurrent = true)
                current = active
                best = winner
                // The new link's probe measurement is the prior; its first live sample (next tick) is the baseline.
                baseline = active
                baselineLive = false
                weak = false
                level = 0
                fadedRetries = 0
                persistBest(winner)
                rememberTop(context, results)
                LogRepository.i(
                    "[Agent] moved the tunnel to ${winner.label} ${winner.endpoint} (latency=${winner.latencyMs}ms " +
                        "kbps=${winner.kbps}, score=${(winner.score * 100).toInt()}% vs ${(activeNow.score * 100).toInt()}%) without a gap",
                )
            } else {
                LogRepository.w("[Agent] switch to ${winner.endpoint} did not happen -> keeping the current link")
                reason = "switch_failed"
                baseline = activeNow
                // The link before the switch is still warm: back to it without a handshake.
                val standbyRestored = host.fallbackToStandby()
                ConnectionQualityDiagnostics.log(
                    "standby_fallback",
                    "reason" to "switch_failed",
                    "outcome" to if (standbyRestored) "restored" else "unavailable",
                    "old_family" to ConnectionQualityDiagnostics.routeFamily(winner),
                    "new_family" to ConnectionQualityDiagnostics.routeFamily(activeNow),
                )
                if (standbyRestored) {
                    LogRepository.i("[Agent] back on the previous link (hot standby)")
                    active = activeNow
                    current = activeNow
                }
            }
            if (optimizeSearch) turboOptimizationPending = false
            if (signal >= 0) tuning.outcome(signal, switched = ok)
            ticks = 0
            silentStreak = 0
            ewma = -1f
            rttHistory.clear()
            liveSamples = 1
            LinkIntelligence.save(context, memory, tuning)
            publish(state(ScoutPhase.KEEPING, intervalSec))
        }
    }

    /**
     * The strongest measured route that still beats [current] and whose core still answers — measured a moment ago,
     * but a core is a process, and the first switch of the last release went to a core that no longer did. A dead
     * one is released and the next candidate is tried, so a winner is never lost to its own runner.
     */
    private suspend fun pickVerified(ranked: List<Probe>, accept: (ScoutCandidate) -> Boolean, release: (Probe) -> Unit): Pair<ScoutCandidate, Probe>? {
        var remaining = ranked
        while (remaining.isNotEmpty()) {
            val p = remaining.firstOrNull { accept(it.candidate) } ?: return null
            val w = p.candidate
            val rtt = runCatching { LinkProbe.ping(p.port, "verify", VERIFY_TIMEOUT_SEC, retryOnFailure = false) }.getOrDefault(-1)
            if (rtt >= 0 || LinkProbe.portOpen(p.port)) return w to p
            LogRepository.w("[Agent] ${w.label} ${w.endpoint} measured ${(w.score * 100).toInt()}% but its core no longer answers (rtt=$rtt) -> next candidate")
            release(p)
            remaining = remaining.filterNot { it === p }
        }
        return null
    }

    // ------------------------------------------------------------------ measuring

    /** The link the tunnel is on right now, measured through the user-facing port. */
    private suspend fun measureCurrent(
        base: AetherConfig,
        port: Int,
        bytes: Int,
        known: ScoutCandidate?,
        windowNs: Long = LinkProbe.DOWNLOAD_WINDOW_NS,
        callTimeoutSec: Long = 12,
    ): ScoutCandidate {
        val route = known ?: ScoutRoutePlanner.currentCandidate(base)
        val label = route.label
        val r = LinkProbe.measure(port, bytes, "current $label", callTimeoutSec = callTimeoutSec, windowNs = windowNs)
        return ScoutCandidate(
            label = label,
            endpoint = route.endpoint,
            protocol = route.protocol,
            transport = route.transport,
            path = route.path,
            latencyMs = r.latencyMs,
            kbps = r.kbps,
            score = if (r.ok) LinkProbe.score(r.latencyMs, r.kbps, r.failures) else 0f,
            ok = r.ok,
            isCurrent = true,
            samples = r.samples,
            throughputSamples = r.throughputSamples,
        )
    }

    /**
     * Starts a throw-away core on [port] pinned to the candidate's edge, measures it, leaves it running for the caller.
     *
     * The core listens only once its edge answered the handshake and data-plane check, so "listening" alone is not
     * success: the route still needs a measured HTTP response and download. A pinned direct route gets the bounded
     * listener wait below; GOOL and configured-upstream paths receive longer minimum waits because their setup has
     * extra handshakes. The whole search deadline still cancels probes that have not finished by its tail.
     */
    private suspend fun probeCandidate(base: AetherConfig,
         cand: ScoutCandidate,
         port: Int,
         bindHost: String,
         bytes: Int,
         timeoutMs: Long = PROBE_TIMEOUT_MS,
         windowNs: Long = LinkProbe.DOWNLOAD_WINDOW_NS,
        gate: (suspend (Int) -> Boolean)? = null,
        deadlineAtStart: Long = Long.MAX_VALUE,
        measurementBudgetMs: Long = MEASURE_TIMEOUT_MS,
        callTimeoutSec: Long = PROBE_CALL_TIMEOUT_SEC,
        confirmationThreshold: Float? = GOOD_LINK_SCORE,
        maxDownloadRequests: Int = 3,
        minimumThroughputSamples: Int = 1): Probe {
        val runner = AetherProcessRunner(context, probeMode = true)
        val httpPort = port + PROBE_HTTP_PORT_OFFSET
        val cfg = probeConfig(base, cand, httpPort)
        var result = cand.copy(ok = false, latencyMs = -1, kbps = -1, score = 0f)
        var listening = false
        try {
            // Reserve both local listeners before spawning the core. A connect probe can miss a socket that is bound
            // but not listening yet; that used to start a doomed core and leave the next probe on the same port.
            val requiredPorts = listOf(port, httpPort)
            if (!LocalPortAvailability.awaitBindable(bindHost, requiredPorts, PORT_RELEASE_WAIT_MS)) {
                val blocked = LocalPortAvailability.unavailablePorts(bindHost, requiredPorts)
                LogRepository.w("[Scout] ${cand.label} ${cand.endpoint}: probe listener port(s) ${blocked.joinToString()} are still occupied -> skipping this port")
                return Probe(runner, cfg, port, httpPort, result)
            }
            val startedAt = System.currentTimeMillis()
            // Phase 1, the handshake: the core gets [timeoutMs] to put its listener up (longer through the
            // Psiphon road, where every handshake round trip costs a few more).
            val handshakeMs = when {
                cfg.upstreamProxyEnabled -> maxOf(timeoutMs, PORT_WAIT_ROAD_MS)
                cfg.protocol == AetherProtocol.GOOL -> maxOf(timeoutMs, PORT_WAIT_GOOL_MS)
                else -> timeoutMs
            }
            listening = withTimeoutOrNull(handshakeMs) {
                runner.start(cfg, "$bindHost:$port", onCodeRequired = {})
                var up = false
                while (!up) {
                    val st = runner.connectionStatus.value
                    if (st == ConnectionStatus.ERROR) break
                    if (st == ConnectionStatus.SOCKS_READY || LinkProbe.portOpen(port)) {
                        up = true
                        break
                    }
                    delay(150)
                }
                up
            } == true
            if (!listening) {
                val why = if (runner.connectionStatus.value == ConnectionStatus.ERROR) "core gave up" else "no listener within ${handshakeMs / 1000}s (edge not answering the handshake)"
                LogRepository.i("[Scout] ${cand.label} ${cand.endpoint} on port $port: no answer ($why)")
                return Probe(runner, cfg, port, httpPort, result)
            }
            // Keep the give-up guard aware of a core that's listening while its bounded measurement runs.
            // Returning here used to hand back an unmeasured candidate as a failure, so every successful handshake
            // was thrown away before link quality could be tested.
            listeningProbes.incrementAndGet()
            val readyAfterMs = System.currentTimeMillis() - startedAt
            // Phase 2, the measurement, with a budget of its own: three round trips and one or two downloads
            // (a second one on the warm connection for a contender), the steady-state figure the search ranks on.
            // Each request is cut off after [PROBE_CALL_TIMEOUT_SEC] on its own, so a stalled edge cannot hold
            // its slot for longer than the measurement budget. The budget is the search's time left, so a probe
            // started late never runs past the search's deadline (1.17.2: 31 s on a 14 s budget).
            val measureBudget = min(measurementBudgetMs, (deadlineAtStart - System.currentTimeMillis()).coerceAtLeast(MIN_MEASURE_MS))
            val r = withTimeoutOrNull(measureBudget) {
                delay(250)
                LinkProbe.measure(
                    port,
                    bytes,
                    "${cand.label} ${cand.endpoint}",
                    confirmAboveScore = confirmationThreshold,
                    maxDownloadRequests = maxDownloadRequests,
                    callTimeoutSec = callTimeoutSec,
                    windowNs = windowNs,
                    gate = gate,
                    minimumThroughputSamples = minimumThroughputSamples,
                )
            }
            if (r != null && r.ok) {
                result = cand.copy(
                    ok = true,
                    latencyMs = r.latencyMs,
                    kbps = r.kbps,
                    score = LinkProbe.score(r.latencyMs, r.kbps, r.failures),
                    samples = r.samples,
                    throughputSamples = r.throughputSamples,
                )
                LogRepository.i("[Scout] ${cand.label} ${cand.endpoint} on port $port: listening after $readyAfterMs ms, measured in ${System.currentTimeMillis() - startedAt - readyAfterMs} ms")
            } else {
                LogRepository.i("[Scout] ${cand.label} ${cand.endpoint} on port $port: no answer (${if (r == null) "measurement did not finish in ${measureBudget / 1000}s" else "measurement failed"})")
            }
        } catch (e: Throwable) {
            // Cancelled or failed: this core is nobody's session. (The caller releases the finished probes.)
            runCatching { runner.release() }
            throw e
        } finally {
            if (listening) listeningProbes.decrementAndGet()
        }
        return Probe(runner, cfg, port, httpPort, result)
    }

    /** Milliseconds left before the search deadline, never less than [MIN_PROBE_TIMEOUT_MS]. */
    private fun budgetLeft(deadline: Long): Long = (deadline - System.currentTimeMillis()).coerceAtLeast(MIN_PROBE_TIMEOUT_MS)

    private fun probeConfig(base: AetherConfig, cand: ScoutCandidate, httpPort: Int): AetherConfig {
        // Route application and probing share one builder so the route measured here is exactly the one that can be
        // adopted or switched to later. GOOL receives both pinned hops; Zero Trust's AUTO candidate retains its auth.
        val route = checkNotNull(ScoutRoutePlanner.applyCandidate(base, cand)) {
            "Unsupported scout route ${cand.protocol}/${cand.transport}/${cand.path}"
        }
        return route.copy(
            // Session-grade from the start: the winning probe may be adopted as the session core. The app confirms
            // its data plane using measured HTTP traffic instead of the core's unreliable startup DNS check.
            quickReconnect = false,
            smartReconnect = base.smartReconnect,
            reconnectRetryLimit = base.reconnectRetryLimit,
            reconnectSecs = base.reconnectSecs,
            noDataCheck = true,
            validateSecs = PROBE_VALIDATE_SECS,
            httpProxyEnabled = true,
            httpPort = httpPort.toString(),
            cloakEnabled = false,
            mimEnabled = false,
            psiphonEnabled = false,
            psiphonOnly = false,
            torEnabled = false,
            shareHotspot = false,
            firewallMark = "",
            bestConnectionEnabled = false,
            instantConnect = false,
            scanMode = AetherScanMode.TURBO,
        )
    }

    // ------------------------------------------------------------------ candidates

    /** Builds a capped, fair route set, with compatible remembered routes mixed into their own family. */
    private fun buildCandidates(
        base: AetherConfig,
        seeds: List<ScoutCandidate>,
        metered: Boolean = isMetered(),
    ): List<ScoutCandidate> = ScoutRoutePlanner.buildCandidates(
        config = base,
        seeds = seeds,
        shuffledIps = ScoutRoutePlanner.edgeIps.shuffled(Random(System.nanoTime())),
        maxCandidates = if (metered) METERED_MAX_CANDIDATES else MAX_CANDIDATES,
        preferredProtocol = base.protocol.name.lowercase(),
        preferredTransport = ScoutRoutePlanner.currentCandidate(base).transport,
    )

    private fun mergeResults(old: List<ScoutCandidate>, fresh: List<ScoutCandidate>): List<ScoutCandidate> {
        val freshKeys = fresh.map(ScoutRoutePlanner::routeKey).toSet()
        return old.filter { ScoutRoutePlanner.routeKey(it) !in freshKeys } + fresh
    }

    /**
     * Probe ports sit well above the session's (+1/+2) and the HTTP entry point's: [PROBE_PORT_COUNT] of them, so a
     * window of [PARALLEL] always finds a free one even with the kept core and an adopted session core among them.
     */
    private fun probePorts(userPort: Int): List<Int> = List(PROBE_PORT_COUNT) { i -> userPort + 10 + i }

    /** Network classification is sampled once per search so its cap and measurement policy stay consistent. */
    private fun isMetered(): Boolean = try {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (_: Exception) {
        true
    }

    /** Sample OS power/thermal constraints once for each live comparison wave. */
    private fun readDeviceConstraints(): ScoutResourcePolicy.DeviceConstraints {
        val powerManager = runCatching {
            context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        }.getOrNull()
        val powerSaveMode = runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)
        val thermalLimited = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
            powerManager?.currentThermalStatus?.let { it >= PowerManager.THERMAL_STATUS_MODERATE } == true
        }.getOrDefault(false)
        return ScoutResourcePolicy.DeviceConstraints(
            powerSaveMode = powerSaveMode,
            thermalLimited = thermalLimited,
        )
    }

    /** One pre-connect download request per candidate on metered links; unmetered links retain their confirmation pass. */
    private fun downloadBytes(metered: Boolean): Int = if (metered) METERED_PROBE_BYTES else UNMETERED_PROBE_BYTES

    /** Download size of a live wave (the session is carrying the user's traffic next to the probes). */
    private fun liveBytes(metered: Boolean): Int = if (metered) LIVE_BYTES_METERED else LIVE_BYTES_UNMETERED

    private fun publish(state: ScoutState) {
        Bridge.scoutState.value = state
    }

    private fun persistBest(c: ScoutCandidate) {
        rememberBest(context, c, if (twoLayerSession) KEY_BEST_2L else KEY_BEST)
    }

    /** True while the session's cores dial through a road (Psiphon), i.e. the two-layer link. */
    private val twoLayerSession: Boolean
        get() = runCatching { host.sessionConfig().upstreamProxyEnabled }.getOrDefault(false)

    data class SavedBest(
        val protocol: String,
        val endpoint: String,
        val transport: String,
        val label: String,
        val path: String = ScoutRoutePlanner.DIRECT_PATH,
        /** Original save time; retained routes must expire from their actual measurement, not from a later merge. */
        val savedAtMs: Long = 0L,
    )

    companion object {
        const val KEY_BEST = "scout_last_best"
        /** The strongest few edges of the last search, measured first next time. */
        const val KEY_TOP = "scout_top_links"
        const val REMEMBERED_FIRST = 3
        const val TOP_TTL_MS: Long = 24 * 60 * 60 * 1000L
        /** Remembered best link of the two-layer session (kept apart from the single-layer one). */
        const val KEY_BEST_2L = "scout_last_best_2l"
        /** Endpoint marker for a candidate that scans its own gateway instead of dialling a pinned edge. */
        const val AUTO_ENDPOINT = "auto"
        /** Per-candidate budget for auto-scan candidates (the core has to find a gateway first). */
        const val AUTO_PROBE_TIMEOUT_MS: Long = 20_000L
        const val BEST_TTL_MS: Long = 12 * 60 * 60 * 1000L
        /** Wall-clock budget of the search that runs before every connect (a bounded window of [PARALLEL] probes).
         *  14 s: a link that needs longer than this to answer is not a fast link — the core's own hunt (0.2 s per edge
         *  on average) takes over and the background watch optimises later. */
        const val PRE_BUDGET_MS: Long = 14_000L
        /** Past the budget, the probes still in flight get this long to finish; then they are cut and the result stands.
         *  Every measurement is bounded by the search's time left (see probeCandidate), so the tail only covers a
         *  download that is already in flight — the search ends at budget + tail, never at 31 s (1.17.2). */
        const val PRE_TAIL_MS: Long = 3_000L
        /** How long probes still in flight may finish after a strong link ended the search (see searchBeforeConnect). */
        const val STRONG_GRACE_MS: Long = 2_500L
        /** When no probe has answered after this share of the budget, the search is given up: nothing is listening. */
        const val PRE_GIVEUP_SHARE: Float = 0.75f
        /** Listener wait for a pinned direct route; GOOL and configured-upstream routes have longer minimum waits. */
        const val PROBE_TIMEOUT_MS: Long = 5_000L
        /** Minimum listener wait for a candidate launched near the search deadline. */
        const val MIN_PROBE_TIMEOUT_MS: Long = 4_000L
        /** Minimum measurement window once a probe core is listening. */
        const val MIN_MEASURE_MS: Long = 5_000L
        /** Upper bound for a probe's HTTP measurement; the shared search deadline can cut it shorter. */
        const val MEASURE_TIMEOUT_MS: Long = 13_000L
        /** Per-request cut-off of a probe measurement (seconds). */
        const val PROBE_CALL_TIMEOUT_SEC: Long = 10L
        /** The probe cores also expose an HTTP proxy (the chain's upstream) this many ports above their SOCKS port. */
        const val PROBE_HTTP_PORT_OFFSET = 100
        const val PROBE_VALIDATE_SECS = 6
        /** Lower bound of the handshake budget when the probe dials through the Psiphon road (two-layer link). */
        const val PORT_WAIT_ROAD_MS: Long = 12_000L
        /** GOOL pays an identity provisioning and two WireGuard handshakes before its listener is up (1.18.7 log: twelve probes declared dead at 5 s, the core's own hunt then took 26 s). */
        const val PORT_WAIT_GOOL_MS: Long = 9_000L
        /** How long a released core may keep its port before the next probe gives up on it. */
        const val PORT_RELEASE_WAIT_MS: Long = 1_500L
        const val MAX_CANDIDATES = 12
        /** Candidates of one pre-connect search on a metered link (one wave of [PARALLEL]). */
        const val METERED_MAX_CANDIDATES = 6
        /** Requested body size for a metered pre-connect download. */
        const val METERED_PROBE_BYTES = 120_000
        /** Unmetered pre-connect samples retain their 1 MB body and a second request when quality warrants it. */
        const val UNMETERED_PROBE_BYTES = 1_000_000
        /** Every metered candidate probe gets exactly one HTTP download request, including when it fails. */
        const val METERED_DOWNLOAD_REQUEST_LIMIT = 1
        /** Unmetered probes retain two measurement rounds plus the existing short-stream retry. */
        const val UNMETERED_DOWNLOAD_REQUEST_LIMIT = 3

        /** A per-candidate data cap shared by startup and live scouting. */
        internal fun candidateDownloadRequestLimit(metered: Boolean): Int =
            if (metered) METERED_DOWNLOAD_REQUEST_LIMIT else UNMETERED_DOWNLOAD_REQUEST_LIMIT

        /** Metered startup probes trade a repeat-download confirmation for a hard one-body candidate budget. */
        internal fun preconnectConfirmAboveScore(metered: Boolean): Float? = if (metered) null else GOOD_LINK_SCORE

        /** Upper bound on requested download payload (not total radio bytes, which also include protocol overhead). */
        internal fun preconnectPayloadBudgetBytes(metered: Boolean, candidateCount: Int): Long {
            val cap = if (metered) METERED_MAX_CANDIDATES else MAX_CANDIDATES
            val candidates = candidateCount.coerceIn(0, cap).toLong()
            val requestsPerCandidate = candidateDownloadRequestLimit(metered)
            val bytesPerDownload = if (metered) METERED_PROBE_BYTES else UNMETERED_PROBE_BYTES
            return candidates * requestsPerCandidate.toLong() * bytesPerDownload.toLong()
        }

        /** Maximum number of short-lived cores measuring concurrently during the pre-connect search. */
        const val PARALLEL = 6
        /** Probe cores bind userPort+10..+10+PROBE_PORT_COUNT-1 (their HTTP proxies 100 above). */
        const val PROBE_PORT_COUNT = 8
        /** Edges raced in each background re-search (the session's best so far plus new ones). */
        const val RESEARCH_WIDTH = 6
        /** The kept core must still answer at the end of the search; past this age a dead one is not trusted. */
        const val KEPT_CORE_MAX_AGE_MS: Long = 30_000L
        /** A measured link at or above this score ends the pre-connect search at once (see LinkProbe.score):
         *  roughly 4 Mbit/s at 200 ms, or 10 Mbit/s at 500 ms — a repeatable route at that level is worth connecting on. */
        const val STRONG_LINK_SCORE: Float = 0.62f
        /** After [MIN_TESTED_FOR_GOOD] edges a link at this score (about 2 Mbit/s at 350 ms) is good enough:
         *  measuring every edge costs more than it gains. */
        const val GOOD_LINK_SCORE: Float = 0.46f
        const val MIN_TESTED_FOR_GOOD = 6
        const val RECHECK_TOP = 3
        // The switch margins themselves live in LinkIntelligence.decide (margin x1.2 healthy / x1
        //  x1.25 / x1.0, switch cost 0.03 + 0.03 while the user downloads).

        // ---- the agent (the live watch). One tick is one tiny request through the user's own port; a search runs
        // on schedule, when the heartbeat asks for one, or the moment the link goes silent — never next to the
        // user's own download. A link that only got slower is measured and logged, never replaced (1.18.0).

        /** Sensing tick of the agent; two missed ticks start recovery without waiting half a minute. */
        const val AGENT_TICK_MS: Long = 5_000L
        /** This many ticks without an answer while the user is idle: the link is silent, replaced at once. */
        const val AGENT_SILENT_TICKS = 2
        /** Any sustained real download above 20 KB/s is protected; recovery probes use tiny repeated samples beside it. */
        const val USER_ACTIVE_BPS = 20_000L
        /** A faded link that a search could not replace is rechecked at this minimum interval. */
        const val AGENT_COOLDOWN_MS: Long = 20_000L
        /** Width of the agent's search wave: light = a healthy link's scheduled look; normal = a faded link; wide =
         *  the second wave, or a faded link the previous search could not replace. */
        const val LIVE_WIDTH_LIGHT = 2
        /** History kept for the layered chart on the card (newest last). */
        const val HISTORY_MAX = 90

        // ---- self-tuning (LinkIntelligence.Tuning): bounds of the two learned thresholds
        const val TUNING_SLOW_MIN = 1.5f
        const val TUNING_MIN_SHARE = 0.2f
        /** Live waves: normally two cores; one when the user is active or a Psiphon chain is carrying traffic. */
        const val LIVE_PARALLEL = 2
        const val LIVE_PARALLEL_BUSY = 1
        const val LIVE_WIDTH = 2
        const val LIVE_WIDTH_DEGRADED = 4
        /** Current-link and candidate checks are short so recovery does not wait on a full speed-test-sized sample. */
        const val LIVE_MEASURE_BUDGET_MS: Long = 6_000L
        const val LIVE_CHAIN_MEASURE_BUDGET_MS: Long = 9_000L
        const val LIVE_PROBE_CALL_TIMEOUT_SEC: Long = 6L
        const val LIVE_CHAIN_PROBE_CALL_TIMEOUT_SEC: Long = 10L
        const val VERIFY_TIMEOUT_SEC: Int = 4
        /** Live waves stop after a short sample; the current session stays primary and user traffic has priority. */
        const val LIVE_WINDOW_NS: Long = 2_000_000_000L
        const val LIVE_BYTES_UNMETERED = 250_000
        const val LIVE_BYTES_METERED = 120_000
        const val LIVE_BYTES_BUSY = 32_000

        /** The best link of the last 12 hours, if any — seeded into the next search first. */
        fun loadSavedBest(context: Context, key: String = KEY_BEST): SavedBest? {
            val raw = try {
                getSettings(PlatformContext(context)).getString(key, "")
            } catch (_: Exception) {
                ""
            }
            return parseSaved(raw, BEST_TTL_MS)
        }

        /** The strongest compatible routes of the last [TOP_TTL_MS], best first. */
        fun loadTop(context: Context): List<SavedBest> {
            val raw = try {
                getSettings(PlatformContext(context)).getString(KEY_TOP, "")
            } catch (_: Exception) {
                ""
            }
            return raw.split("\n").mapNotNull { line -> parseSaved(line) }.take(REMEMBERED_FIRST)
        }

        /**
         * Merges a search's verdicts into the remembered links (best first, at most [REMEMBERED_FIRST]).
         * An edge measured now replaces its own older record — a hit with the new figures, a miss with nothing
         * (it drops out). Edges not measured this time keep their record until it ages out ([TOP_TTL_MS]).
         * Overwriting the whole list used to erase every remembered edge whenever one search measured nothing
         * (1.18.1 log: "0 remembered edge(s)" after a search whose probes died on a port collision), so the
         * next connect started from scratch and paid the full search again.
         */
        fun rememberTop(context: Context, ranked: List<ScoutCandidate>) {
            runCatching {
                val merged = mergeRememberedTop(loadTop(context), ranked, System.currentTimeMillis())
                getSettings(PlatformContext(context)).putString(KEY_TOP, merged.joinToString("\n", transform = ::serializeSaved))
            }
        }

        /** Pure merge used by [rememberTop]: only routes actually measured now receive a new expiry window. */
        internal fun mergeRememberedTop(
            existing: List<SavedBest>,
            ranked: List<ScoutCandidate>,
            nowMs: Long,
        ): List<SavedBest> {
            val fresh = ranked.filter {
                LinkIntelligence.isPromotionEligible(it) && (it.endpoint.contains(":") || it.endpoint == AUTO_ENDPOINT)
            }
                .distinctBy(ScoutRoutePlanner::routeKey)
                .sortedByDescending { LinkIntelligence.utility(it) }
                .map { candidate ->
                    SavedBest(
                        protocol = candidate.protocol,
                        endpoint = candidate.endpoint,
                        transport = candidate.transport,
                        label = candidate.label,
                        path = ScoutRoutePlanner.normalizePath(candidate.path),
                        savedAtMs = nowMs,
                    )
                }
            val measuredNow = ranked.map(ScoutRoutePlanner::routeKey).toSet()
            val kept = existing.filter { saved ->
                savedAsCandidate(saved)?.let { ScoutRoutePlanner.routeKey(it) !in measuredNow } ?: true
            }
            return (fresh + kept).distinctBy { saved ->
                savedAsCandidate(saved)?.let(ScoutRoutePlanner::routeKey) ?:
                    ScoutRoutePlanner.routeKey(saved.protocol, saved.transport, saved.path, saved.endpoint)
            }.take(REMEMBERED_FIRST)
        }

        internal fun serializeSaved(saved: SavedBest): String =
            "${saved.protocol}|${saved.endpoint}|${saved.transport}|${saved.label}|${ScoutRoutePlanner.normalizePath(saved.path)}|${saved.savedAtMs}"

        /** Drops only one protocol/transport/path/edge record; sibling routes remain eligible. */
        fun forgetTopRoute(context: Context, candidate: ScoutCandidate) {
            runCatching {
                val key = ScoutRoutePlanner.routeKey(candidate)
                val rest = loadTop(context).filterNot { saved ->
                    savedAsCandidate(saved)?.let(ScoutRoutePlanner::routeKey) == key
                }
                getSettings(PlatformContext(context)).putString(KEY_TOP, rest.joinToString("\n", transform = ::serializeSaved))
            }
        }

        internal fun parseSaved(
            line: String,
            ttlMs: Long = TOP_TTL_MS,
            nowMs: Long = System.currentTimeMillis(),
        ): SavedBest? {
            val parts = line.split("|")
            if (parts.size < 5) return null
            val hasPath = parts.size >= 6
            val rawPath = if (hasPath) parts[4].trim() else ScoutRoutePlanner.DIRECT_PATH
            if (!rawPath.equals(ScoutRoutePlanner.DIRECT_PATH, ignoreCase = true) &&
                !rawPath.equals(ScoutRoutePlanner.UPSTREAM_PATH, ignoreCase = true)
            ) return null
            val path = ScoutRoutePlanner.normalizePath(rawPath)
            val timestampIndex = if (hasPath) 5 else 4
            val ts = parts.getOrNull(timestampIndex)?.trim()?.toLongOrNull() ?: return null
            if (nowMs - ts > ttlMs) return null
            val endpoint = parts[1].trim()
            if (!endpoint.contains(":") && endpoint != AUTO_ENDPOINT) return null
            return SavedBest(
                protocol = parts[0].trim().lowercase(),
                endpoint = endpoint,
                transport = parts[2].trim(),
                label = parts[3].trim(),
                path = ScoutRoutePlanner.normalizePath(path),
                savedAtMs = ts,
            )
        }

        /** Startup stops after repeatable latency samples and usable speed; [ScoutCandidate.throughputSamples] stays separate.
         *  Metered pre-connect probes intentionally keep one download per candidate, so only live handoffs require two. */
        fun strongEnough(best: ScoutCandidate, tested: Int): Boolean {
            val repeatableAndUsable = LinkIntelligence.isPromotionEligible(best) && best.samples >= 2
            return repeatableAndUsable &&
                (best.score >= STRONG_LINK_SCORE || (tested >= MIN_TESTED_FOR_GOOD && best.score >= GOOD_LINK_SCORE))
        }

        /**
         * A repeatably strong route is enough to connect on; waiting for every other compatible family in that case
         * only extends the user's startup while extra cores compete for the same radio. The lower "good" tier still
         * compares every required family before ending early.
         */
        internal fun shouldStopPreconnectSearch(
            best: ScoutCandidate,
            tested: Int,
            measured: List<ScoutCandidate>,
            requiredFamilies: Set<String>,
        ): Boolean {
            if (!strongEnough(best, tested)) return false
            if (best.score >= STRONG_LINK_SCORE) return true
            val coveredFamilies = measured.map(ScoutRoutePlanner::familyKey).toSet()
            return coveredFamilies.containsAll(requiredFamilies)
        }

        /**
         * End once every probe is complete; at the give-up point, cancel queued/handshaking probes only when there is
         * no usable route and no listener is still producing a measurement.
         */
        internal fun shouldEndPreconnectSearch(
            measured: List<ScoutCandidate>,
            listeningProbes: Int,
            activeProbes: Int,
            giveUpReached: Boolean,
        ): Boolean = activeProbes == 0 || (
            giveUpReached && listeningProbes == 0 && measured.none { LinkIntelligence.isPromotionEligible(it) }
        )

        fun rememberBest(context: Context, c: ScoutCandidate, key: String = KEY_BEST) {
            runCatching {
                getSettings(PlatformContext(context)).putString(key, "${c.protocol}|${c.endpoint}|${c.transport}|${c.label}|${ScoutRoutePlanner.normalizePath(c.path)}|${System.currentTimeMillis()}")
            }
        }

        /** Clears the remembered link (an empty record reads as "none"). */
        fun forgetSavedBest(context: Context, key: String = KEY_BEST) {
            runCatching { getSettings(PlatformContext(context)).putString(key, "") }
        }

        /** Turns a remembered link back into a candidate the search can measure first. */
        fun savedAsCandidate(saved: SavedBest): ScoutCandidate? {
            if (!saved.endpoint.contains(":") && saved.endpoint != AUTO_ENDPOINT) return null
            return ScoutCandidate(
                label = saved.label.ifEmpty { saved.protocol.uppercase() },
                endpoint = saved.endpoint,
                protocol = saved.protocol,
                transport = saved.transport,
                path = ScoutRoutePlanner.normalizePath(saved.path),
            )
        }
    }
}
