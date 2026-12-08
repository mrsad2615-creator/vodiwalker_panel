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
import io.github.immaghzbad.aetherst.shared.model.ScoutSample
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
 * user watches the search): the edges of the user's own protocol are raced through real cores, at
 * most [PARALLEL] at a time, each started on its own port pinned to one edge and measured through
 * its SOCKS listener (median latency of three requests, request failures, a short download). A
 * core that finishes frees its slot for the next edge at once, so the search never waits for the
 * slowest edge of a wave, and a lossy edge keeps its handshake window ([PROBE_TIMEOUT_MS]) instead
 * of being declared dead while the handshake is still being retransmitted. The strongest core is
 * kept alive and handed to the controller, which adopts it as the session (no second handshake)
 * the rest are stopped. When nothing answers the controller does a normal (scanning) connect.
 * The whole search is bounded by [PRE_BUDGET_MS] and ends early once a link is clearly strong.
 *
 * Phase 2, AFTER the connect ([startWatching]): every [AetherConfig.bestConnectionIntervalMin]
 * minutes (3 by default) the live link is measured again and a fresh wave of edges — the best of
 * this session plus new ones — is searched; a link that is clearly stronger replaces the live one
 * through the [Host] without dropping the tunnel (the winning core is handed over and adopted, so
 * the switch costs no second handshake either).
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
         * Best effort: puts the Psiphon chain back in front of the core for this session (direct link dead,
         * nothing direct answered the search). False when the chain cannot be raised; never throws.
         */
        suspend fun chainFallback(): Boolean = false

        /** Flip the tunnel back to the link before the last switch while it is still warm (see the agent's ladder). */
        suspend fun fallbackToStandby(): Boolean = false

        /** The new link proved itself: the standby is let go. */
        fun releaseStandby() {}
    }

    /** Outcome of the pre-connect search: the strongest measured link plus every measurement. */
    data class SearchResult(
        val winner: ScoutCandidate?,
        val results: List<ScoutCandidate>,
        val tested: Int,
        val durationMs: Long,
    )

    /**
     * The winning probe core, still running: it was validated by real traffic during the search and is
     * already on the strongest measured edge. The controller adopts it as the session core instead of
     * a second handshake (which WARP egress too often fails to confirm). [httpPort] is the HTTP proxy
     * it exposes — the Psiphon chain's upstream.
     */
    class LiveCore(val runner: AetherProcessRunner, val candidate: ScoutCandidate, val config: AetherConfig, val port: Int, val httpPort: Int)

    private data class Slot(val protocol: String, val transport: String, val port: Int, val label: String, val pinned: Boolean = true)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** A finished probe: its core process, the config it runs with and the measured candidate. */
    private class Probe(val runner: AetherProcessRunner, val cfg: AetherConfig, val port: Int, val httpPort: Int, val candidate: ScoutCandidate)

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

    /** Set by the controller when the live link goes silent: the countdown ends and a search runs now. */
    @Volatile
    private var recheckNow = false

    val isRunning: Boolean get() = running

    // ------------------------------------------------------------------ phase 1: search before the connect

    /**
     * Measures the candidate edges with short-lived cores and returns the strongest one. Runs inside
     * the caller's connect coroutine (so cancelling the connect cancels the search) and never
     * spends more than about [budgetMs]; it ends after the first wave once a link is clearly strong.
     * The strongest core stays alive for [takeCore].
     */
    suspend fun searchBeforeConnect(config: AetherConfig, seeds: List<ScoutCandidate> = emptyList(), budgetMs: Long = PRE_BUDGET_MS): SearchResult {
        val started = System.currentTimeMillis()
        Bridge.scoutCountdown.value = 0
        val deadline = started + budgetMs
        val bytes = downloadBytes()
        val base = host.sessionConfig()
        val bindHost = host.bindHost()
        val pool = probePorts(host.userPort()).filter { it !in host.busyPorts() }
        // Edges that failed repeatedly on this device sit out the first part of the pre-connect search (cooldown,
        // see LinkIntelligence.EdgeMemory); the budget goes to the ones that answered before.
        val candidates = LinkIntelligence.Memory.load(context).rank(buildCandidates(base, seeds), System.currentTimeMillis(), MAX_CANDIDATES)
        val total = candidates.size
        val measured = ArrayList<ScoutCandidate>(total)
        releaseCore()
        publish(ScoutState(phase = ScoutPhase.SEARCHING, progress = 0f, tested = 0, total = total, candidates = emptyList()))

        // Bounded window: at most [PARALLEL] probe cores at any time, and a slot freed by a finished probe goes
        // to the next edge at once (a wave of six used to wait for its slowest edge before starting the next).
        val window = Semaphore(PARALLEL)
        // Ports of the probes still running; a new probe never lands on one of them.
        val busyPorts: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val lock = Any()
        // Set once a measured link is strong enough: the edges not started yet are skipped.
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        // When the last measurement finished: a link is dialled fresh only while its measurement is this recent.
        var lastMeasuredAt = started

        suspend fun runOne(c: ScoutCandidate, ordinal: Int) {
            val timeout = if (c.endpoint == AUTO_ENDPOINT) min(AUTO_PROBE_TIMEOUT_MS, budgetLeft(deadline)) else min(PROBE_TIMEOUT_MS, budgetLeft(deadline))
            val port = synchronized(lock) {
                val taken = busyPorts + setOfNotNull(kept?.port, host.activeCorePort())
                (pool.firstOrNull { it !in taken } ?: pool[ordinal % pool.size]).also { busyPorts += it }
            }
            try {
                val p = probeCandidate(base, c, port, bindHost, bytes, timeout, deadlineAtStart = deadline)
                // The cores to stop once the bookkeeping is done: stopping one waits for its process, never under the lock.
                var retired: Probe? = null
                val snapshot = synchronized(lock) {
                    measured += p.candidate
                    lastMeasuredAt = System.currentTimeMillis()
                    val prev = kept
                    val prevSpare = spare
                    if (p.candidate.ok && (prev == null || p.candidate.score > prev.candidate.score)) {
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
                    } else if (p.candidate.ok && (prevSpare == null || p.candidate.score > prevSpare.candidate.score)) {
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
                        progress = (snapshot.size.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                        tested = snapshot.size,
                        total = total,
                        candidates = snapshot,
                    ),
                )
                // Faster connect: a link that is already strong ends the search instead of measuring every edge.
                val bestSoFar = snapshot.filter { it.ok }.maxByOrNull { it.score }
                if (bestSoFar != null && strongEnough(bestSoFar, snapshot.size)) {
                    stop.set(true)
                    LogRepository.i(
                        "[Scout] strong link after ${snapshot.size} of $total probes (${bestSoFar.label} ${bestSoFar.endpoint}, " +
                            "latency=${bestSoFar.latencyMs}ms kbps=${bestSoFar.kbps} score=${(bestSoFar.score * 100).toInt()}%) -> no more edges start, the probes in flight finish and the connect follows",
                    )
                }
            } finally {
                busyPorts -= port
            }
        }

        // Hard bound: new probes stop starting at the deadline, and the ones still running (a handshake that is
        // retransmitting, a download in flight) are cut this much later; whatever was measured by then is the result.
        // Every edge gets its own coroutine at once; the semaphore keeps only [PARALLEL] of them measuring.
        val probes = ArrayList<Job>()
        withTimeoutOrNull(budgetMs + PRE_TAIL_MS) {
            coroutineScope {
                candidates.forEachIndexed { i, c ->
                    probes += launch {
                        window.withPermit {
                            if (!host.sessionLive() || stop.get() || System.currentTimeMillis() > deadline) return@withPermit
                            runOne(c, i)
                        }
                    }
                }
                // Nothing answered for most of the budget: nothing is listening. Cut the probes in flight and connect
                // on the default edge instead of waiting the tail out (the 43 s -> "nothing answered" case).
                launch {
                    val giveUpAt = started + (budgetMs * PRE_GIVEUP_SHARE).toLong()
                    fun anyAnswered(): Boolean = synchronized(lock) { measured.any { it.ok } }
                    while (isActive && System.currentTimeMillis() < giveUpAt) {
                        delay(500)
                        if (anyAnswered()) return@launch
                    }
                    if (isActive && !anyAnswered()) {
                        LogRepository.w("[Scout] no edge answered after ${(budgetMs * PRE_GIVEUP_SHARE / 1000).toInt()}s -> giving the search up; the core's own hunt takes over")
                        probes.forEach { it.cancel() }
                    }
                }
                // A strong link is found: the probes still in flight get [STRONG_GRACE_MS] to finish a measurement
                // that is already running (it may hold a better edge), then the ones still handshaking are cut.
                // Waiting them out added 10-15 s to every connect on a good carrier (1.17.2: keeper measured at
                // 02:42:45, the search still running at 02:43:03).
                launch {
                    while (isActive && !stop.get()) delay(200)
                    if (!isActive) return@launch
                    delay(STRONG_GRACE_MS)
                    if (stop.get() && probes.any { it.isActive }) {
                        val running = probes.count { it.isActive }
                        LogRepository.i("[Scout] strong link found -> cutting the $running probe(s) still in flight after ${STRONG_GRACE_MS / 1000.0}s")
                        probes.forEach { it.cancel() }
                    }
                }
            }
        }
        // A kept core that stopped answering while the rest was measured is no session candidate.
        // The runner-up is checked first: when it answers, it takes the best one's place at once (no second
        // search, no unmeasured edge) — the best core is still given its one chance after that.
        // The search's verdicts go into the edge memory like a live wave's (the pre-search never used to record,
        // so an edge that measured well and died a moment later was ranked first again every connect: 1.17.2's
        // :1701 edges). A kept core that stopped answering is recorded as a failure on top of its hit.
        val memory = LinkIntelligence.Memory.load(context)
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
                lostEdges += spareProbe.candidate.endpoint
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
                lostEdges += survivor.candidate.endpoint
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
        val ranked = measured.filter { it.ok }.sortedByDescending { it.score }
        // The winner must be a link whose core is alive: the best measured one when its core answered, else the
        // runner-up that just took over. A measured link with no core is only dialled fresh when the measurement
        // is recent enough (see below) and nothing alive outranks it.
        // No core alive: the best measured edge that did not just fail its alive check is dialled fresh (1.17.2:
        // the dead :1701 keeper was either pinned again or, past 12 s from the search's start, dropped for a
        // 34 s unmeasured connect). The age counts from the last measurement, not from the search's start.
        var winner = ranked.firstOrNull { it.endpoint !in lostEdges }
        if (winner != null && kept == null) {
            if (System.currentTimeMillis() - lastMeasuredAt > KEPT_CORE_MAX_AGE_MS) {
                LogRepository.w("[Scout] the best measured link lost its core and the measurement is old -> not pinning it")
                winner = null
            }
        }
        val alive = kept
        if (alive != null && winner != null && winner.endpoint != alive.candidate.endpoint) {
            // The runner-up took over: the search's result follows the core that is actually alive.
            winner = alive.candidate
        }
        val duration = System.currentTimeMillis() - started
        val tested = measured.size
        LogRepository.i(
            "[Scout] pre-connect search finished in ${duration / 1000}s: tested=$tested of $total ok=${ranked.size}" +
                (winner?.let { " -> ${it.label} ${it.endpoint} latency=${it.latencyMs}ms kbps=${it.kbps}" } ?: " -> nothing answered") +
                (if (kept != null) " (its core is kept alive as the session)" else ""),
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

    /** Hands the kept core over exactly once; null when no core is alive. The runner-up core is released here. */
    fun takeCore(): LiveCore? {
        val k = kept ?: run { releaseSpare(); return null }
        kept = null
        releaseSpare()
        return LiveCore(k.runner, k.candidate, k.cfg, k.port, k.httpPort)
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
        kept?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
        kept = null
        releaseSpare()
    }

    private fun releaseSpare() {
        spare?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
        spare = null
    }

    // ------------------------------------------------------------------ phase 2: watch after the connect

    /** Starts the background re-searches for a tunnel that is up (on [SearchResult.winner] or on the normal link). */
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

    /** Ends the countdown of the running watch: the next re-search starts within a second (the link went silent). */
    fun requestRecheck() {
        if (!running) return
        recheckNow = true
    }

    /** Internet-capable network, validated or not (the tunnel often works while Android's own probe fails). */
    private fun networkUp(): Boolean = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork ?: return false
        cm.getNetworkCapabilities(net)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) {
        true
    }

    fun stop() {
        running = false
        job?.cancel()
        job = null
        releaseCore()
        Bridge.scoutState.value = ScoutState(phase = ScoutPhase.IDLE)
        Bridge.scoutCountdown.value = 0
    }

    private suspend fun watch(config: AetherConfig, initial: SearchResult) {
        val intervalSec = config.bestConnectionIntervalMin.coerceIn(30, 60) * 60
        val userPort = host.userPort()
        // The link is measured where it is: the session core itself. The user port is the mux, and with the chain up
        // the mux sends the test traffic over Psiphon — the agent then judged the WireGuard link by the chain's
        // numbers (1.17.1: 201 ms / 12 Mb/s when locked on, "slow, 1041 ms / 1160 kb/s" a minute later) and
        // searched and switched on every check. The chain's own worth is ChainEgress's question, not the agent's.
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
        val livePorts = HashSet<Int>()

        fun release(p: Probe) {
            runCatching { p.runner.release() }
            livePorts -= p.port
            LinkProbe.forgetPort(p.port)
        }

        /**
         * One wave of probes: the session's strongest edges so far (never the one in use) filled up with fresh
         * ones, at most [parallel] cores at a time — the session core is carrying the user's traffic right now,
         * and six cores racing next to it slowed the link it was meant to improve. Short downloads ([windowNs]):
         * the figure is comparable across the wave and with the live link, and leaves the user's traffic room.
         */
        suspend fun probeWave(cfg: AetherConfig, excluded: Set<String>, width: Int, parallel: Int, bytes: Int, gate: suspend (Int) -> Boolean): List<Probe> {
            val nowMs = System.currentTimeMillis()
            // The session's strongest edges so far (never the one in use), then the fresh ones — ordered by what
            // every edge has delivered on this device before (LinkIntelligence.Memory.rank): proven edges first,
            // the ones in cooldown after repeated failures last.
            val known = memory.rank(
                results
                    .filter { it.ok && it.endpoint !in excluded }
                    .distinctBy { it.endpoint }
                    .sortedByDescending { it.score }
                    .take(RECHECK_TOP) + buildCandidates(cfg, emptyList()).filter { c -> c.endpoint !in excluded && results.none { r -> r.ok && r.endpoint == c.endpoint } },
                nowMs,
                width,
            )
            val fresh = emptyList<ScoutCandidate>()
            val sessionPort = host.activeCorePort()
            val pool = probePorts(userPort).filter { it != sessionPort && it !in livePorts && it !in host.busyPorts() }
            // The cooling ones at the end are left out unless the wave is short of candidates: a dead edge must not
            // cost a 10 s verify timeout on every search until its cooldown is over.
            val room = min(width, pool.size)
            val candidates = (known + fresh).take(room)
            val cooling = candidates.count { (memory[it.endpoint]?.cooldownLeft(nowMs) ?: 0L) > 0L }
            if (cooling > 0) LogRepository.i("[Scout] $cooling edge(s) in cooldown at the end of this wave (left out unless nothing else answers)")
            if (candidates.isEmpty()) return emptyList()
            return coroutineScope {
                val window = Semaphore(parallel)
                candidates.mapIndexed { i, c ->
                    async {
                        window.withPermit {
                            val port = pool[i % pool.size]
                            livePorts += port
                            probeCandidate(cfg, c, port, host.bindHost(), bytes, PROBE_TIMEOUT_MS, windowNs = LIVE_WINDOW_NS, gate = gate)
                        }
                    }
                }.awaitAll()
            }
        }

        // ---- the agent: senses the live link every tick, searches on its own the moment the link fades, and on schedule
        var ticks = 0
        var silentStreak = 0
        var slowStreak = 0
        var ewma = -1f
        var trendStreak = 0
        var deferredMs = 0L
        // After a search that replaced nothing, a link that is still faded is looked at again after this long (not
        // every three ticks): the edges are the same carrier's, and a wave a minute would be the contention itself.
        var cooldownUntil = 0L
        var netWaitLogged = false
        // Right after a switch (or the connect) the radio is busy with the chain's tunnels re-establishing: a
        // throughput sample from there reads low and must not pass for a faded link.
        var settledAt = System.currentTimeMillis()
        // True once the baseline's round trip came from a live sample (see the re-measurement in the tick).
        var baselineLive = false
        // True once the baseline's throughput came from a live download.
        var baselineKbpsLive = false
        val rttHistory = ArrayList<Int>(8)
        var liveSamples = 1
        val downloadEvery = if (metered) AGENT_DOWNLOAD_EVERY_TICKS_METERED else AGENT_DOWNLOAD_EVERY_TICKS

        fun recordSample(rtt: Int, kbps: Int = -1) {
            history += ScoutSample(System.currentTimeMillis(), rtt, kbps)
            while (history.size > HISTORY_MAX) history.removeAt(0)
        }

        while (running && host.sessionLive()) {
            delay(AGENT_TICK_MS)
            if (!running || !host.sessionLive()) break
            val cfg = host.sessionConfig()
            // Busy while the user downloads or a dashboard measurement is on the radio: a probe or a live sample next
            // to another download reads the other one's share (1.17.1: the chain's throughput measured while the
            // exit lookup and two speed tests ran).
            val busy = host.userDownloadBps() > USER_ACTIVE_BPS || Bridge.fastestMeasuring.value
            ticks += 1

            // 1. Sense: one tiny request through the user's own port. While the user's own download fills the link the
            //    sample says nothing about the link (and nothing is "silent" — the download proves it is alive).
            val rtt = if (busy) -2 else runCatching { LinkProbe.ping(linkPort(), "agent", 8) }.getOrDefault(-1)
            if (rtt >= 0) {
                liveRtt = rtt
                silentStreak = 0
                ewma = if (ewma < 0) rtt.toFloat() else ewma * 0.7f + rtt * 0.3f
                rttHistory += rtt
                while (rttHistory.size > 8) rttHistory.removeAt(0)
                liveSamples = min(liveSamples + 1, 3)
                recordSample(rtt)
            } else if (rtt == -1) {
                silentStreak += 1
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
            val baseRtt = baseline?.latencyMs ?: -1
            val slowFactor = tuning.slowFactor
            // "Slow" is relative to the link's own baseline; without one (no edge known yet) only the absolute
            // score judges it — a plain 600 ms link is not slow just because nobody measured it when it locked on.
            val slow = rtt >= 0 && ewma >= AGENT_SLOW_MIN_MS && baseRtt > 0 && ewma >= baseRtt * slowFactor
            slowStreak = if (slow) slowStreak + 1 else if (rtt >= 0) 0 else slowStreak
            val silent = !busy && silentStreak >= AGENT_SILENT_TICKS
            // The trend: a link whose round trip keeps climbing (≥ 60 ms per tick for the last six) while already
            // well above what it was locked on at, is going down — searched before it is gone, make-before-break.
            // Two ticks in a row (20 s): one tick with a 2-3 s round trip while the next measurement 3 s later says
            // 142 ms is a burst of loss on the carrier, not a link going down (1.17.3 log, 15:11 and 15:15).
            val slope = LinkIntelligence.trend(rttHistory)
            val trendNow = rtt >= 0 && baseRtt > 0 && rtt >= baseRtt * 1.5f && slope >= AGENT_TREND_MS_PER_TICK
            trendStreak = if (trendNow) trendStreak + 1 else 0
            val trending = trendStreak >= AGENT_TREND_TICKS
            // A link judged faded at the last look is looked at again once its retry delay has passed — on the agent's
            // own, sooner each time it is not replaced (1, 2, 4, then every 5 min) — instead of being left alone until
            // the half-hour mark (1.17.0: "nothing stronger -> next look in 1800s" on a 16 % link).
            val weakRetryDue = weak && System.currentTimeMillis() >= cooldownUntil
            var fadedNow = silent || slowStreak >= AGENT_SLOW_TICKS || trending || weakRetryDue
            var whyText = ""
            var signal = -1
            var why: String? = null
            if (silent) {
                signal = LinkIntelligence.SIGNAL_SILENT
                why = "silent"
            } else if (slowStreak >= AGENT_SLOW_TICKS) {
                signal = LinkIntelligence.SIGNAL_SLOW
                why = "slow"
            } else if (trending) {
                signal = LinkIntelligence.SIGNAL_TREND
                why = "trend"
            } else if (weakRetryDue) {
                why = "still faded"
            }
            // 2. Throughput of the live link now and then, when the user is idle (a throttled link keeps a fine RTT):
            //    a fall to a share of what it delivered when it was locked on is a faded link too.
            val base = baseline
            val settled = System.currentTimeMillis() - settledAt >= SWITCH_SETTLE_MS
            if (!busy && !fadedNow && settled && base != null && base.ok && ticks % downloadEvery == 0) {
                val now = measureCurrent(cfg, linkPort(), liveBytes(metered), active, windowNs = LIVE_WINDOW_NS).copy(isCurrent = true)
                current = now
                if (now.ok) {
                    liveSamples = min(liveSamples + 1, 3)
                    recordSample(now.latencyMs, now.kbps)
                    active = active?.copy(latencyMs = now.latencyMs, kbps = now.kbps, score = now.score, ok = true, isCurrent = true, samples = now.samples) ?: now
                    // The throughput baseline is the first live download too (the probe's figure was measured on an
                    // idle radio through another core: next to the user's own traffic every live sample read lower).
                    if (!baselineKbpsLive && now.kbps > 0) {
                        baseline = base.copy(kbps = now.kbps, score = LinkProbe.score(now.latencyMs, now.kbps))
                        baselineKbpsLive = true
                        LogRepository.i("[Agent] throughput baseline for ${active?.label} ${active?.endpoint} set on the live path: ${now.kbps} kb/s (probe core said ${base.kbps} kb/s)")
                        publish(state(ScoutPhase.KEEPING, intervalSec))
                        continue
                    }
                    val dropShare = tuning.tpDropShare
                    if (base.kbps >= AGENT_TP_DROP_MIN_KBPS && now.kbps in 1 until (base.kbps * dropShare).toInt()) {
                        fadedNow = true
                        why = "throughput"
                        signal = LinkIntelligence.SIGNAL_THROUGHPUT
                        whyText = "throughput ${now.kbps} kb/s vs ${base.kbps} kb/s when locked on (share $dropShare)"
                    }
                } else if (rtt < 0) {
                    silentStreak += 1
                }
            }

            // The code (shown on the card) and the figure (the log) of why the link is judged faded — after every
            // detector has had its say.
            val whyDetail = when (why) {
                "silent" -> "silent for ${silentStreak * AGENT_TICK_MS / 1000}s"
                "slow" -> "rtt ${ewma.toInt()} ms (smoothed) vs $baseRtt ms when locked on (factor $slowFactor)"
                "trend" -> "rtt climbing ${slope.toInt()} ms per tick over the last ${rttHistory.size}, now ${rttHistory.lastOrNull() ?: -1} vs $baseRtt when locked on"
                "throughput" -> whyText
                else -> ""
            }

            // 3. Decide: on schedule (30 min / 1 h), when asked (the heartbeat saw the link stall — a death the agent
            //    did not see coming, which it learns from), or when faded (after the cooldown of the previous search).
            val scheduled = ticks * AGENT_TICK_MS / 1000 >= intervalSec
            val asked = recheckNow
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
            val cooledDown = System.currentTimeMillis() >= cooldownUntil
            if (!((fadedNow && cooledDown) || scheduled || asked)) {
                // A new link that has answered for two ticks since the switch has proven itself: the standby goes.
                if (ticks >= 2 && !fadedNow) host.releaseStandby()
                val nextLookSec = if (weak) ((cooldownUntil - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0) else intervalSec - (ticks * AGENT_TICK_MS / 1000L).toInt()
                Bridge.scoutCountdown.value = nextLookSec
                publish(state(ScoutPhase.KEEPING, nextLookSec))
                continue
            }
            // A healthy link's scheduled look waits for the user's download to finish (at most DEFER_MAX_MS): the
            // probes would compete with it. A faded link is replaced at once — only the wave is narrower while the
            // user is busy.
            if (!fadedNow && busy && deferredMs < DEFER_MAX_MS) {
                deferredMs += AGENT_TICK_MS
                Bridge.scoutCountdown.value = 0
                publish(state(ScoutPhase.KEEPING, 0))
                continue
            }
            deferredMs = 0
            recheckNow = false
            if (asked && why == null) tuning.missed(LinkIntelligence.SIGNAL_SILENT)
            if (signal >= 0) tuning.fired(signal)
            reason = why ?: if (asked) "heartbeat" else "scheduled"
            searches += 1
            cooldownUntil = System.currentTimeMillis() + AGENT_COOLDOWN_MS
            val whyLog = if (whyDetail.isNotEmpty()) "$why ($whyDetail)" else reason
            LogRepository.i(
                "[Agent] re-search: $whyLog (live rtt=${if (liveRtt >= 0) "${liveRtt}ms" else "—"}, user ${if (busy) "downloading" else "idle"}, " +
                    "last check ${ticks * AGENT_TICK_MS / 1000}s ago, level $level)",
            )

            val bytes = liveBytes(metered)
            // The ladder: light (2 edges, one core) → normal (4, two cores) → wide (6, two cores); one core at a
            // time whenever the user is downloading. A scheduled look of a healthy link is always light.
            val width = when {
                !fadedNow -> LIVE_WIDTH_LIGHT
                level >= 2 -> LIVE_WIDTH_DEGRADED
                else -> LIVE_WIDTH
            }
            val parallel = if (busy) LIVE_PARALLEL_BUSY else if (width <= LIVE_WIDTH_LIGHT) 1 else LIVE_PARALLEL

            // The link in use, measured through the user's own port before any probe starts (skipped when it is
            // silent: there is nothing to measure and the probes should not wait for it).
            val prev = active
            val now = if (silent && prev != null) {
                prev.copy(ok = false, isCurrent = true)
            } else {
                measureCurrent(cfg, linkPort(), bytes, active, windowNs = LIVE_WINDOW_NS).copy(isCurrent = true)
            }
            current = now
            val activeNow = prev?.copy(latencyMs = now.latencyMs, kbps = now.kbps, score = now.score, ok = now.ok, isCurrent = true, samples = if (silent) prev.samples else now.samples) ?: now
            active = activeNow
            // The share test needs a baseline measured on the live path (its throughput too): against the probe core's
            // idle-radio score every live sample read "faded" a minute after each switch (1.17.3: 54 % vs 84 %).
            val faded = fadedNow || !now.ok || now.score < WEAK_LINK_SCORE ||
                (baselineKbpsLive && base != null && base.ok && base.score >= WEAK_LINK_SCORE && now.score < base.score * FADE_SHARE)
            weak = faded
            val curSamples = if (silent) liveSamples else max(liveSamples, now.samples)
            LogRepository.i(
                "[Agent] check: ${activeNow.label} ${activeNow.endpoint} ${activeNow.latencyMs} ms ${activeNow.kbps} kb/s " +
                    "score=${(activeNow.score * 100).toInt()}%" + (base?.let { " (locked on ${(it.score * 100).toInt()}%)" } ?: "") +
                    (if (faded) " -> faded" else " -> healthy") +
                    (host.flowsSummary().takeIf { it.isNotEmpty() }?.let { " | flows since mux up: $it" } ?: "") +
                    (if (host.chainUp()) " | chain up" else ""),
            )
            publish(state(ScoutPhase.KEEPING, intervalSec))

            // The judgement of a finished probe against the live link: switch only on a clear gain (see
            // LinkIntelligence.decide), and stop the wave the moment one candidate clears it — every further probe
            // is contention for the link it was meant to improve.
            fun judge(c: ScoutCandidate): Boolean {
                if (!c.ok) return false
                val rel = memory[c.endpoint]?.reliability ?: 0.5f
                val d = LinkIntelligence.decide(activeNow, curSamples, c, c.samples, rel, faded, busy, host.chainUp())
                LogRepository.i("[Agent] judge ${c.label} ${c.endpoint}: score=${(c.score * 100).toInt()}% samples=${c.samples} reliability=${"%.2f".format(rel)} -> ${d.explain}")
                return d.switch
            }
            // A download is only paid for an edge whose round trip could still win: the live link's own, with room.
            val gateRtt = if (activeNow.ok && activeNow.latencyMs > 0) maxOf((activeNow.latencyMs * 1.6f).toInt(), 600) else Int.MAX_VALUE
            val gate: suspend (Int) -> Boolean = { best -> best <= gateRtt }
            suspend fun wave(excluded: Set<String>, w: Int, p: Int): List<Probe> = probeWave(cfg, excluded, w, p, bytes, gate)

            // 4. Search: one wave; a faded link that nothing beat gets a second, wider wave (the first wave's cores
            //    are gone by then, so their ports and the phone's radios are free for it).
            val probed = HashSet<String>()
            probed += activeNow.endpoint
            var probes = wave(probed, width, parallel)
            probed += probes.map { it.candidate.endpoint }
            val measured = probes.map { it.candidate }.toMutableList()
            for (p in probes) memory.record(p.candidate)
            var ranked = probes.filter { it.candidate.ok }.sortedByDescending { LinkIntelligence.utility(it.candidate.score, it.candidate.samples, memory[it.candidate.endpoint]?.reliability ?: 0.5f) }
            var pick = pickVerified(ranked, { judge(it) }) { release(it) }
            if (pick == null && faded && level < 2) {
                probes.forEach { release(it) }
                val second = wave(probed, LIVE_WIDTH_DEGRADED, parallel)
                probed += second.map { it.candidate.endpoint }
                measured += second.map { it.candidate }
                for (p in second) memory.record(p.candidate)
                probes = second
                ranked = second.filter { it.candidate.ok }.sortedByDescending { LinkIntelligence.utility(it.candidate.score, it.candidate.samples, memory[it.candidate.endpoint]?.reliability ?: 0.5f) }
                pick = pickVerified(ranked, { judge(it) }) { release(it) }
            }
            // Background probes never become the session unless they win: the rest is released now.
            for (p in probes) {
                if (p !== pick?.second) release(p)
            }
            results = mergeResults(results, measured)

            if (pick == null) {
                val nextLookSec = if (faded) fadedRetrySec(++fadedRetries) else intervalSec
                if (faded) cooldownUntil = System.currentTimeMillis() + nextLookSec * 1000L
                LogRepository.i(
                    "[Agent] re-search: nothing stronger than the link in use (${activeNow.label} ${activeNow.endpoint}, " +
                        "score=${(activeNow.score * 100).toInt()}%, ${probes.size} edges measured) -> keeping it; next look in ${nextLookSec}s",
                )
                // A silent direct link that no direct edge replaced: the chain (the user's own setting, released earlier
                // because direct was faster) goes back in front of the core — the agent's one move across layers, and
                // only when the direct road is blocked.
                if (silent && ranked.isEmpty() && host.chainFallback()) {
                    reason = "chain"
                    settledAt = System.currentTimeMillis()
                    LogRepository.i("[Agent] direct link silent, no direct edge answered -> Psiphon chain raised again for this session")
                }
                if (signal >= 0) tuning.outcome(signal, switched = false)
                // Still faded after a search that replaced nothing: the next one is wider (or the chain, if direct is dead).
                if (faded) level = min(level + 1, 2) else fadedRetries = 0
                // The link as it measures now is the new reference: a further drop — or a weak absolute score — is what
                // flags the next check, so one bad stretch does not turn every later check into a double search.
                baseline = activeNow
                ticks = 0
                slowStreak = 0
                silentStreak = 0
                LinkIntelligence.save(context, memory, tuning)
                publish(state(ScoutPhase.KEEPING, nextLookSec))
                continue
            }
            val found = pick!!
            val winner = found.first
            val liveProbe = found.second
            publish(state(ScoutPhase.SWITCHING, 0, switchingTo = winner))
            val live = LiveCore(liveProbe.runner, liveProbe.candidate, liveProbe.cfg, liveProbe.port, liveProbe.httpPort)
            livePorts -= liveProbe.port
            val ok = try {
                host.switchTo(winner, live)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Agent] switch error: ${e.localizedMessage}")
                runCatching { live.runner.release() }
                false
            }
            if (ok) {
                switches += 1
                active = winner.copy(isCurrent = true)
                current = active
                best = winner
                // The new link's probe measurement is the prior; its first live sample (next tick) is the baseline.
                baseline = active
                baselineLive = false
                baselineKbpsLive = false
                settledAt = System.currentTimeMillis()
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
                settledAt = System.currentTimeMillis()
                // The link before the switch is still warm: back to it without a handshake.
                if (host.fallbackToStandby()) {
                    LogRepository.i("[Agent] back on the previous link (hot standby)")
                    active = activeNow
                    current = activeNow
                }
            }
            if (signal >= 0) tuning.outcome(signal, switched = ok)
            ticks = 0
            slowStreak = 0
            silentStreak = 0
            ewma = -1f
            rttHistory.clear()
            liveSamples = 1
            LinkIntelligence.save(context, memory, tuning)
            publish(state(ScoutPhase.KEEPING, intervalSec))
        }
    }

    /**
     * The strongest measured link that still beats [current] and whose core still answers — measured a moment ago,
     * but a core is a process, and the first switch of the last release went to a core that no longer did. A dead
     * one is released and the next candidate is tried, so a winner is never lost to its own runner.
     */
    private suspend fun pickVerified(ranked: List<Probe>, accept: (ScoutCandidate) -> Boolean, release: (Probe) -> Unit): Pair<ScoutCandidate, Probe>? {
        var remaining = ranked
        while (remaining.isNotEmpty()) {
            val p = remaining.firstOrNull { accept(it.candidate) } ?: return null
            val w = p.candidate
            val rtt = runCatching { LinkProbe.ping(p.port, "verify", 8) }.getOrDefault(-1)
            if (rtt >= 0 || LinkProbe.portOpen(p.port)) return w to p
            LogRepository.w("[Agent] ${w.label} ${w.endpoint} measured ${(w.score * 100).toInt()}% but its core no longer answers (rtt=$rtt) -> next candidate")
            release(p)
            remaining = remaining.filterNot { it === p }
        }
        return null
    }

    // ------------------------------------------------------------------ measuring

    /** Delay before the next look at a faded link: 1 min, 2, 4, then every 5 min. */
    private fun fadedRetrySec(retries: Int): Int = (FADED_RETRY_BASE_SEC shl (retries - 1).coerceIn(0, 4)).coerceAtMost(FADED_RETRY_CAP_SEC)

    /** The link the tunnel is on right now, measured through the user-facing port. */
    private suspend fun measureCurrent(base: AetherConfig, port: Int, bytes: Int, known: ScoutCandidate?, windowNs: Long = LinkProbe.DOWNLOAD_WINDOW_NS): ScoutCandidate {
        val label = known?.label ?: protocolLabel(base)
        val proto = known?.protocol ?: base.protocol.name.lowercase()
        val transport = known?.transport ?: if (base.protocol == AetherProtocol.MASQUE && base.h2Mode) "h2" else if (base.protocol == AetherProtocol.MASQUE) "h3" else "udp"
        val endpoint = known?.endpoint ?: "—"
        val r = LinkProbe.measure(port, bytes, "current $label", windowNs = windowNs)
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
            samples = r.samples,
        )
    }

    /**
     * Starts a throw-away core on [port] pinned to the candidate's edge, measures it, leaves it running for the caller.
     *
     * The core listens only once its edge answered the handshake and the data-plane check, so "listening" is the
     * verdict. It gets the whole probe budget to get there: the core's own handshake window for a pinned edge is
     * 10 s with retransmits, and a lossy 400 ms link legitimately needs 6-9 s of it. The old 5 s wait declared
     * such an edge dead while its handshake was still being retransmitted, which is how a search of twelve edges
     * came home with one or none. Only a core that reports an error, or whose process gives up, ends the wait early.
     */
    private suspend fun probeCandidate(base: AetherConfig,
         cand: ScoutCandidate,
         port: Int,
         bindHost: String,
         bytes: Int,
         timeoutMs: Long = PROBE_TIMEOUT_MS,
         windowNs: Long = LinkProbe.DOWNLOAD_WINDOW_NS,
        gate: (suspend (Int) -> Boolean)? = null,
        deadlineAtStart: Long = Long.MAX_VALUE): Probe {
        val runner = AetherProcessRunner(context, probeMode = true)
        val httpPort = port + PROBE_HTTP_PORT_OFFSET
        val cfg = probeConfig(base, cand, httpPort)
        var result = cand.copy(ok = false, latencyMs = -1, kbps = -1, score = 0f)
        try {
            // The core released on this port a moment ago must be gone first (its listener dies with the process).
            waitForPortFree(port, PORT_RELEASE_WAIT_MS)
            val startedAt = System.currentTimeMillis()
            // Phase 1, the handshake: the core gets [timeoutMs] to put its listener up (longer through the
            // Psiphon road, where every handshake round trip costs a few more).
            val handshakeMs = if (cfg.upstreamProxyEnabled) maxOf(timeoutMs, PORT_WAIT_ROAD_MS) else timeoutMs
            val listening = withTimeoutOrNull(handshakeMs) {
                runner.start(cfg, "$bindHost:$port", onCodeRequired = {}, inputProvider = { "" })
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
            val readyAfterMs = System.currentTimeMillis() - startedAt
            // Phase 2, the measurement, with a budget of its own: three round trips and one or two downloads
            // (a second one on the warm connection for a contender), the steady-state figure the search ranks on.
            // Each request is cut off after [PROBE_CALL_TIMEOUT_SEC] on its own, so a stalled edge cannot hold
            // its slot for longer than the measurement budget. The budget is the search's time left, so a probe
            // started late never runs past the search's deadline (1.17.2: 31 s on a 14 s budget).
            val measureBudget = min(MEASURE_TIMEOUT_MS, (deadlineAtStart - System.currentTimeMillis()).coerceAtLeast(MIN_MEASURE_MS))
            val r = withTimeoutOrNull(measureBudget) {
                delay(250)
                LinkProbe.measure(port, bytes, "${cand.label} ${cand.endpoint}", confirmAboveScore = GOOD_LINK_SCORE, callTimeoutSec = PROBE_CALL_TIMEOUT_SEC, windowNs = windowNs, gate = gate)
            }
            if (r != null && r.ok) {
                result = cand.copy(ok = true, latencyMs = r.latencyMs, kbps = r.kbps, score = LinkProbe.score(r.latencyMs, r.kbps, r.failures), samples = r.samples)
                LogRepository.i("[Scout] ${cand.label} ${cand.endpoint} on port $port: listening after $readyAfterMs ms, measured in ${System.currentTimeMillis() - startedAt - readyAfterMs} ms")
            } else {
                LogRepository.i("[Scout] ${cand.label} ${cand.endpoint} on port $port: no answer (${if (r == null) "measurement did not finish in ${MEASURE_TIMEOUT_MS / 1000}s" else "measurement failed"})")
            }
        } catch (e: Throwable) {
            // Cancelled or failed: this core is nobody's session. (The caller releases the finished probes.)
            runCatching { runner.release() }
            throw e
        }
        return Probe(runner, cfg, port, httpPort, result)
    }

    /** Milliseconds left before the search deadline, never less than [MIN_PROBE_TIMEOUT_MS]. */
    private fun budgetLeft(deadline: Long): Long = (deadline - System.currentTimeMillis()).coerceAtLeast(MIN_PROBE_TIMEOUT_MS)

    /**
     * The second hop of a pinned GOOL probe: the next WARP edge of the pool on the outer edge's own port (that
     * port answered WireGuard on this carrier a moment ago, so it is the one worth trying first). Deterministic
     * per outer edge, so a candidate measures the same path every time. Never the outer edge itself.
     */
    private fun innerHopFor(outer: String): String {
        val outerIp = outer.substringBefore(":")
        val port = outer.substringAfter(":", "2408")
        val idx = EDGE_IPS.indexOf(outerIp).let { if (it < 0) 0 else it }
        val ip = EDGE_IPS[(idx + 1) % EDGE_IPS.size]
        return "$ip:$port"
    }

    private suspend fun waitForPortFree(port: Int, maxMs: Long) {
        var waited = 0L
        while (waited < maxMs && LinkProbe.portOpen(port)) {
            delay(100)
            waited += 100
        }
    }

    private fun probeConfig(base: AetherConfig, cand: ScoutCandidate, httpPort: Int): AetherConfig {
        val proto = runCatching { AetherProtocol.valueOf(cand.protocol.uppercase()) }.getOrDefault(base.protocol)
        // A pinned edge dials one gateway; "auto" lets the core scan its own (GOOL inside the two-layer link).
        val pinned = cand.endpoint.contains(":")
        // Two-layer link: keep the road (Psiphon SOCKS) from the session so the probe measures the real path.
        val road = base.upstreamProxyEnabled && base.upstreamProxy.isNotBlank()
        // GOOL is two nested WireGuard hops. With only the outer edge pinned the core scans for an inner one,
        // which takes longer than any probe budget: every GOOL probe came home "not ready in time" (a search of
        // twelve measured none, and the connect fell back to an unmeasured one). Both hops are pinned here, so
        // the probe core dials and listens within seconds; the session core still scans for its own inner hop.
        val goolPinned = pinned && proto == AetherProtocol.GOOL
        return base.copy(
            protocol = proto,
            h2Mode = cand.transport == "h2",
            peer = if (pinned && !goolPinned) cand.endpoint else "",
            wgPeer = if (pinned && proto == AetherProtocol.WG) cand.endpoint else "",
            wiwOuter = if (goolPinned) cand.endpoint else "",
            wiwInner = if (goolPinned) innerHopFor(cand.endpoint) else "",
            wiwScan = false,
            // Session-grade from the start: the winning probe is adopted as the session core, so it has to
            // reconnect like one. The core's own startup data check (a DNS probe to 8.8.8.8, which WARP egress
            // answers unreliably) stays off — the HTTP measurement through the SOCKS port is the real check.
            quickReconnect = false,
            smartReconnect = base.smartReconnect,
            reconnectRetryLimit = base.reconnectRetryLimit,
            reconnectSecs = base.reconnectSecs,
            noDataCheck = true,
            validateSecs = PROBE_VALIDATE_SECS,
            echEnabled = false,
            httpProxyEnabled = true,
            httpPort = httpPort.toString(),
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
    private fun buildCandidates(base: AetherConfig, seeds: List<ScoutCandidate>): List<ScoutCandidate> {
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
        // Last session's strongest edges of this protocol go first, so a repeat search usually ends after
        // its first wave; a remembered link of another protocol is not a candidate here.
        val proto = base.protocol.name.lowercase()
        val remembered = seeds
            .filter { it.protocol.lowercase() == proto && (it.endpoint.contains(":") || it.endpoint == AUTO_ENDPOINT) }
            .distinctBy { it.endpoint }
            .take(REMEMBERED_FIRST)
        if (remembered.isEmpty()) return fresh
        return remembered.map { it.copy(ok = false, latencyMs = -1, kbps = -1, score = 0f, isCurrent = false) } +
            fresh.filter { c -> remembered.none { it.endpoint == c.endpoint } }.take(MAX_CANDIDATES - remembered.size)
    }

    /**
     * WireGuard edges over the ports WARP answers on, three edges per port in the core's own order (most-open
     * first): a wave of six then covers two ports, so one throttled or blocked port cannot blank the whole wave.
     */
    private fun wgSlots(n: Int): List<Slot> = List(n) { i -> Slot("wg", "udp", WG_PORTS[min(i / WG_EDGES_PER_PORT, WG_PORTS.size - 1)], "WireGuard") }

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

    /**
     * Probe ports sit well above the session's (+1/+2) and the HTTP entry point's: [PROBE_PORT_COUNT] of them, so a
     * window of [PARALLEL] always finds a free one even with the kept core and an adopted session core among them.
     */
    private fun probePorts(userPort: Int): List<Int> = List(PROBE_PORT_COUNT) { i -> userPort + 10 + i }

    /** Light profile: ~300 KB per candidate on mobile data, ~1 MB on Wi-Fi. */
    private fun isMetered(): Boolean = try {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (_: Exception) {
        true
    }

    private fun downloadBytes(): Int = if (isMetered()) 300_000 else 1_000_000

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

    data class SavedBest(val protocol: String, val endpoint: String, val transport: String, val label: String)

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
        const val PRE_TAIL_MS: Long = 6_000L
        /** How long probes still in flight may finish after a strong link ended the search (see searchBeforeConnect). */
        const val STRONG_GRACE_MS: Long = 2_500L
        /** When no probe has answered after this share of the budget, the search is given up: nothing is listening. */
        const val PRE_GIVEUP_SHARE: Float = 0.75f
        /** Budget of one probe core's handshake (the listener wait) — the core's own window for a pinned edge, which
         *  retransmits the handshake at 0.75 s, 2 s, 5 s and 10 s; the measurement has [MEASURE_TIMEOUT_MS] of its own. */
        const val PROBE_TIMEOUT_MS: Long = 10_000L
        const val MIN_PROBE_TIMEOUT_MS: Long = 8_000L
        /** A measurement never gets less than this, whatever is left of the search (one handshake and a download). */
        const val MIN_MEASURE_MS: Long = 5_000L
        /** Budget of the measurement itself once the core listens: three round trips and up to two downloads. */
        const val MEASURE_TIMEOUT_MS: Long = 14_000L
        /** Per-request cut-off of a probe measurement (seconds). */
        const val PROBE_CALL_TIMEOUT_SEC: Long = 6L
        /** The probe cores also expose an HTTP proxy (the chain's upstream) this many ports above their SOCKS port. */
        const val PROBE_HTTP_PORT_OFFSET = 100
        const val PROBE_VALIDATE_SECS = 6
        /** Lower bound of the handshake budget when the probe dials through the Psiphon road (two-layer link). */
        const val PORT_WAIT_ROAD_MS: Long = 12_000L
        /** How long a released core may keep its port before the next probe gives up on it. */
        const val PORT_RELEASE_WAIT_MS: Long = 1_500L
        const val MAX_CANDIDATES = 12
        /** Probe cores measuring at the same time. Six at once on an 8-core phone starved each other and the
         *  measurements themselves (the same edge read 2-3x apart between runs); three leave the cores room and
         *  the phone's radios, while a wave of 12 edges still fits the budget. */
        const val PARALLEL = 3
        /** Probe cores bind userPort+10..+10+PROBE_PORT_COUNT-1 (their HTTP proxies 100 above). */
        const val PROBE_PORT_COUNT = 8
        /** Edges raced in each background re-search (the session's best so far plus new ones). */
        const val RESEARCH_WIDTH = 6
        /** The kept core must still answer at the end of the search; past this age a dead one is not trusted. */
        const val KEPT_CORE_MAX_AGE_MS: Long = 30_000L
        /** A measured link at or above this score ends the pre-connect search at once (see LinkProbe.score):
         *  about 3.5 Mbit/s at 300 ms, or 4 Mbit/s at 450 ms — on these carriers that is as good as an edge gets. */
        const val STRONG_LINK_SCORE: Float = 0.62f
        /** After [MIN_TESTED_FOR_GOOD] edges a link at this score (about 2 Mbit/s at 350 ms) is good enough:
         *  measuring every edge costs more than it gains. */
        const val GOOD_LINK_SCORE: Float = 0.46f
        const val MIN_TESTED_FOR_GOOD = 6
        const val RECHECK_TOP = 3
        // The switch margins themselves live in LinkIntelligence.decide (margin x1.2 healthy / x1
        //  x1.25 / x1.0, switch cost 0.03 + 0.03 while the user downloads).

        /** A link at or below this score is weak in absolute terms (about 1.3 Mbit/s at 300 ms, 2 Mbit/s at 600 ms):
         *  the watch searches wider for a replacement and looks again sooner. */
        const val WEAK_LINK_SCORE: Float = 0.36f
        /** The live link has faded when its score fell below this share of what it measured when it was locked on. */
        const val FADE_SHARE: Float = 0.6f
        // Margins a candidate has to beat a *faded* link by: any stronger link takes over.

        // ---- the agent (the live watch). One tick is one tiny request through the user's own port; a search runs
        // on schedule, when the heartbeat asks for one, or the moment the link fades — never next to the user's
        // own download.

        /** Sensing tick of the agent. */
        const val AGENT_TICK_MS: Long = 10_000L
        /** Smoothed RTT at or above this — and at least `tuning.slowFactor`× (2.0, learned: 1.5..3.5) the link's own
         *  figure when it was locked on — for [AGENT_SLOW_TICKS] ticks in a row is a link that faded. */
        const val AGENT_SLOW_MIN_MS = 500
        const val AGENT_SLOW_TICKS = 3
        /** This many ticks without an answer while the user is idle: the link is silent, replaced at once. */
        const val AGENT_SILENT_TICKS = 3
        /** The user is downloading above this: nothing is judged from the link, no probe starts next to it. */
        const val USER_ACTIVE_BPS = 100_000L
        /** A scheduled look of a healthy link waits for the user's download, at most this long. */
        const val DEFER_MAX_MS: Long = 120_000L
        /** A faded link that a search could not replace is searched again after this long at the earliest. */
        const val AGENT_COOLDOWN_MS: Long = 90_000L
        /** No throughput verdict this long after a switch or a chain change: the radio is busy with the chain's tunnels. */
        const val SWITCH_SETTLE_MS: Long = 90_000L
        /** A faded link the agent could not replace is looked at again after this long, doubling per failed look... */
        const val FADED_RETRY_BASE_SEC: Int = 60
        /** ...up to this: the edges are one carrier's, a wave a minute would itself be the contention. */
        const val FADED_RETRY_CAP_SEC: Int = 300
        /** Throughput checks of the live link while the user is idle, every N ticks (unmetered / metered). */
        const val AGENT_DOWNLOAD_EVERY_TICKS = 30
        const val AGENT_DOWNLOAD_EVERY_TICKS_METERED = 90
        /** A live throughput check under this share of the locked-on figure (itself at least [AGENT_TP_DROP_MIN_KBPS])
         *  is a faded link even with a fine RTT. */
        const val AGENT_TP_DROP_SHARE = 0.4f
        const val AGENT_TP_DROP_MIN_KBPS = 800
        /** A link whose round trip keeps climbing by at least this many ms per tick (over the last six ticks, least
         *  squares) while already 1.5× what it measured when locked on, is going down: searched before it is gone. */
        const val AGENT_TREND_MS_PER_TICK = 60
        /** Ticks in a row the trend must hold before it counts (see the agent's tick). */
        const val AGENT_TREND_TICKS = 2
        /** Width of the agent's search wave: light = a healthy link's scheduled look; normal = a faded link; wide =
         *  the second wave, or a faded link the previous search could not replace. */
        const val LIVE_WIDTH_LIGHT = 2
        /** History kept for the layered chart on the card (newest last). */
        const val HISTORY_MAX = 90

        // ---- self-tuning (LinkIntelligence.Tuning): bounds of the two learned thresholds
        const val TUNING_SLOW_MIN = 1.5f
        const val TUNING_MIN_SHARE = 0.2f
        /** Live waves: cores at a time (one while the user downloads), edges per wave (a light look / a wide search). */
        const val LIVE_PARALLEL = 2
        const val LIVE_PARALLEL_BUSY = 1
        const val LIVE_WIDTH = 4
        const val LIVE_WIDTH_DEGRADED = 6
        /** Live waves measure with short downloads: comparable with each other and with the live link, room for the user. */
        const val LIVE_WINDOW_NS: Long = 3_000_000_000L
        const val LIVE_BYTES_UNMETERED = 1_000_000
        const val LIVE_BYTES_METERED = 400_000
        /** Turbo with no proven edge yet: a short search (the proven-edge core is adopted, so still no second handshake). */
        const val TURBO_PRE_BUDGET_MS: Long = 8_000L

        /** Ports the WARP edges answer WireGuard on (the core's own scan list, most-open first). */
        private val WG_PORTS = listOf(2408, 1701, 4500, 880, 908, 854, 500, 955)
        private const val WG_EDGES_PER_PORT = 3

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

        /** The strongest edges of the last [TOP_TTL_MS], best first. */
        fun loadTop(context: Context): List<SavedBest> {
            val raw = try {
                getSettings(PlatformContext(context)).getString(KEY_TOP, "")
            } catch (_: Exception) {
                ""
            }
            return raw.split("\n").mapNotNull { line -> parseSaved(line) }.take(REMEMBERED_FIRST)
        }

        /** Remembers the strongest measured links (best first) for the next search. */
        fun rememberTop(context: Context, ranked: List<ScoutCandidate>) {
            runCatching {
                val top = ranked.filter { it.ok && (it.endpoint.contains(":") || it.endpoint == AUTO_ENDPOINT) }
                    .sortedByDescending { it.score }
                    .take(REMEMBERED_FIRST)
                // An empty ranked list means "forget them all": the stale link must not survive a failed turbo pin.
                val now = System.currentTimeMillis()
                getSettings(PlatformContext(context)).putString(KEY_TOP, top.joinToString("\n") { c ->
                    "${c.protocol}|${c.endpoint}|${c.transport}|${c.label}|$now"
                })
            }
        }

        private fun parseSaved(line: String): SavedBest? {
            val parts = line.split("|")
            if (parts.size < 5) return null
            val ts = parts[4].trim().toLongOrNull() ?: return null
            if (System.currentTimeMillis() - ts > TOP_TTL_MS) return null
            val endpoint = parts[1].trim()
            if (!endpoint.contains(":") && endpoint != AUTO_ENDPOINT) return null
            return SavedBest(parts[0].trim().lowercase(), endpoint, parts[2].trim(), parts[3].trim())
        }

        /** A link that ends the search early: clearly strong, or good enough once a wave has been measured. */
        fun strongEnough(best: ScoutCandidate, tested: Int): Boolean =
            best.score >= STRONG_LINK_SCORE || (tested >= MIN_TESTED_FOR_GOOD && best.score >= GOOD_LINK_SCORE)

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
         * WARP ports). Spread over the documented ranges so a wave never probes the
         * same /24 twice.
         */
        private val EDGE_IPS = listOf(
            "162.159.192.1", "188.114.96.1", "162.159.193.1", "188.114.97.1", "162.159.195.1", "188.114.98.1",
            "162.159.192.5", "188.114.99.1", "162.159.193.5", "162.159.204.1", "162.159.195.5", "188.114.96.5",
            "188.114.97.250", "162.159.204.5", "188.114.98.5", "188.114.99.5",
        )
    }
}
