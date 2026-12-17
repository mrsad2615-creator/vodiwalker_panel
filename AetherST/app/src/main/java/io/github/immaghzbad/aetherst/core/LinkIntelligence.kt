package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import kotlin.math.min

/**
 * The agent's memory and judgement, kept apart from the probing itself so every rule here is one place.
 *
 * - [EdgeMemory]: what every protocol/transport/path/endpoint route has delivered so far — smoothed score, latency
 *   and throughput, hit/fail streaks, and a cooling-off period after repeated failures. Persisted between sessions
 *   (7 days), so reliable routes are tried first without letting one route family hide the others.
 * - [utility]: one number per link from the probe score, discounted by how sure the measurement is (one sample
 *   is a hint, three are a fact) and by the edge's track record.
 * - [decide]: the explicit switch decision with its margin and cost, able to say why in one line.
 * - [Tuning]: how each signal (silent / slow / throughput / rising RTT) has been doing; nudged by outcomes so an agent that
 *   cries wolf calms down and one that misses deaths wakes up.
 */
object LinkIntelligence {
    const val SIGNAL_SILENT = 0
    const val SIGNAL_SLOW = 1
    const val SIGNAL_THROUGHPUT = 2
    const val SIGNAL_TREND = 3

    /** Normal live handoffs and hot standbys need two successful HTTP downloads, independent of RTT samples. */
    const val SAFE_HANDOFF_MIN_THROUGHPUT_SAMPLES = 2

    /** A single download is enough only for a silent or independently measured unusable current route. */
    fun handoffMinimumThroughputSamples(currentPathUnsuitable: Boolean): Int =
        if (currentPathUnsuitable) 1 else SAFE_HANDOFF_MIN_THROUGHPUT_SAMPLES

    private const val KEY_MEMORY = "scout_edge_memory"
    private const val KEY_TUNING = "scout_agent_tuning"
    private const val MEMORY_TTL_MS = 7 * 24 * 60 * 60 * 1000L
    private const val MEMORY_MAX = 64
    private const val COOLDOWN_BASE_MS = 15 * 60 * 1000L
    private const val COOLDOWN_AFTER = 3
    private const val COOLDOWN_CAP_MS = 6 * 60 * 60 * 1000L
    /** Below this many live candidates the cooling ones are probed again (a network where everything cools is one the memory knows nothing about). */
    private const val MIN_LIVE = 4

    /** One route's track record. Times are wall-clock milliseconds; the key contains no proxy credentials. */
    class EdgeMemory(val routeKey: String) {
        /** Smoothed probe score (0..1), 0 before the first success. */
        var score: Float = 0f
        /** Smoothed latency, ms. */
        var latencyMs: Float = 0f
        /** Smoothed throughput, kbit/s. */
        var kbps: Float = 0f
        var hits: Int = 0
        var fails: Int = 0
        /** Consecutive failures (>0) or successes (<0); 0 = no streak. */
        var streak: Int = 0
        var lastOkAt: Long = 0L
        var lastTryAt: Long = 0L

        /** 0..1 — how likely the edge answers right now (Laplace: one unseen edge starts at ½). */
        val reliability: Float get() = (hits + 1f) / (hits + fails + 2f)

        /**
         * After [COOLDOWN_AFTER] failures in a row the edge is left alone for a while, doubling each time: 15 min,
         * 30, 60 … 6 h. An edge that has never answered on this device cools one failure sooner: a fresh edge that
         * times out twice in a row here is a dead one (1.17.1: three 162.159.x edges, each burning three 10 s
         * verify timeouts per search, every search, for the whole session).
         */
        fun cooldownLeft(now: Long): Long {
            val after = if (hits == 0) COOLDOWN_AFTER - 1 else COOLDOWN_AFTER
            if (streak < after) return 0L
            val back = min(COOLDOWN_CAP_MS, COOLDOWN_BASE_MS shl (streak - after).coerceAtMost(8))
            return (lastTryAt + back - now).coerceAtLeast(0L)
        }

        /** What it delivered × how reliably: the order candidates are tried in. */
        val prior: Float get() = score * reliability

        fun record(ok: Boolean, latencyMs: Int, kbps: Int, score: Float, now: Long) {
            lastTryAt = now
            if (ok) {
                hits += 1
                streak = if (streak < 0) streak - 1 else -1
                lastOkAt = now
                // Smoothed with a 0.5 weight: the last measurement counts as much as the whole history before it.
                this.score = if (this.score <= 0f) score else this.score * 0.5f + score * 0.5f
                this.latencyMs = if (this.latencyMs <= 0f) latencyMs.toFloat() else this.latencyMs * 0.5f + latencyMs * 0.5f
                if (kbps > 0) this.kbps = if (this.kbps <= 0f) kbps.toFloat() else this.kbps * 0.5f + kbps * 0.5f
            } else {
                fails += 1
                streak = if (streak > 0) streak + 1 else 1
                this.score *= 0.5f
            }
        }

        fun serialize(): String = "$routeKey;$score;$latencyMs;$kbps;$hits;$fails;$streak;$lastOkAt;$lastTryAt"

        companion object {
            fun deserialize(line: String, now: Long): EdgeMemory? {
                val p = line.split(";")
                if (p.size < 9) return null
                val lastTry = p[8].toLongOrNull() ?: return null
                if (now - lastTry > MEMORY_TTL_MS) return null
                val m = EdgeMemory(p[0])
                m.score = p[1].toFloatOrNull() ?: 0f
                m.latencyMs = p[2].toFloatOrNull() ?: 0f
                m.kbps = p[3].toFloatOrNull() ?: 0f
                m.hits = p[4].toIntOrNull() ?: 0
                m.fails = p[5].toIntOrNull() ?: 0
                m.streak = p[6].toIntOrNull() ?: 0
                m.lastOkAt = p[7].toLongOrNull() ?: 0L
                m.lastTryAt = lastTry
                return m
            }
        }
    }

    /** The routes this device has measured, by route key (legacy endpoint-only records remain readable). */
    class Memory(private val edges: LinkedHashMap<String, EdgeMemory> = LinkedHashMap()) {
        val size: Int get() = edges.size

        /** Edges with at least two hits and no failure streak: the ones the agent trusts. */
        fun provenCount(): Int = edges.values.count { it.hits >= 2 && it.streak <= 0 }

        /** Route-specific memory, with a legacy endpoint-only fallback for records written before route keys existed. */
        operator fun get(candidate: ScoutCandidate): EdgeMemory? =
            edges[ScoutRoutePlanner.routeKey(candidate)] ?: edges[candidate.endpoint]

        operator fun get(key: String): EdgeMemory? = edges[key]

        /**
         * Orders candidates by the device's track record, while round-robining route families so one historically
         * good protocol cannot hide the first comparison from every other compatible protocol/transport. Cooling
         * routes come last; when enough live routes exist, retain one cooling representative for every family that
         * otherwise would disappear from a strong-mode comparison.
         */
        fun rank(candidates: List<ScoutCandidate>, now: Long, width: Int): List<ScoutCandidate> {
            val (cooling, live) = candidates.partition { (this[it]?.cooldownLeft(now) ?: 0L) > 0L }
            fun fairRank(routes: List<ScoutCandidate>): List<ScoutCandidate> {
                val families = routes.groupBy { ScoutRoutePlanner.familyKey(it) }
                    .values
                    .map { family -> family.sortedByDescending { this[it]?.prior ?: 0f } }
                val ranked = ArrayList<ScoutCandidate>(routes.size)
                val max = families.maxOfOrNull { it.size } ?: 0
                for (i in 0 until max) for (family in families) if (i < family.size) ranked += family[i]
                return ranked
            }
            val liveRanked = fairRank(live)
            val coolingRanked = fairRank(cooling)
            if (liveRanked.size >= width || liveRanked.size >= MIN_LIVE) {
                val liveFamilies = liveRanked.map { ScoutRoutePlanner.familyKey(it) }.toSet()
                val onePerMissingFamily = coolingRanked.distinctBy(ScoutRoutePlanner::familyKey)
                    .filter { ScoutRoutePlanner.familyKey(it) !in liveFamilies }
                return liveRanked + onePerMissingFamily
            }
            return liveRanked + coolingRanked
        }

        fun record(c: ScoutCandidate, now: Long = System.currentTimeMillis()) {
            val key = ScoutRoutePlanner.routeKey(c)
            val m = edges.getOrPut(key) { EdgeMemory(key) }
            m.record(c.ok, c.latencyMs, c.kbps, c.score, now)
        }

        /** A route that measured well and lost its core a moment later: a failure on top of the hit. */
        fun recordLost(c: ScoutCandidate, now: Long = System.currentTimeMillis()) {
            val key = ScoutRoutePlanner.routeKey(c)
            val m = edges.getOrPut(key) { EdgeMemory(key) }
            m.record(false, c.latencyMs, c.kbps, c.score, now)
        }

        fun serialize(now: Long): String = edges.values
            .filter { now - it.lastTryAt <= MEMORY_TTL_MS }
            .sortedByDescending { it.lastTryAt }
            .take(MEMORY_MAX)
            .joinToString("\n") { it.serialize() }

        companion object {
            fun load(context: android.content.Context): Memory {
                val now = System.currentTimeMillis()
                val raw = try { getSettings(PlatformContext(context)).getString(KEY_MEMORY, "") } catch (_: Exception) { "" }
                val map = LinkedHashMap<String, EdgeMemory>()
                raw.split("\n").forEach { line -> EdgeMemory.deserialize(line, now)?.let { map[it.routeKey] = it } }
                return Memory(map)
            }
        }
    }

    /** Confidence in a measurement from how many samples back it: one sample is a hint, three are a fact. */
    fun confidence(samples: Int): Float = when {
        samples <= 1 -> 0.80f
        samples == 2 -> 0.92f
        else -> 1f
    }

    /**
     * The agent's single number for a link: the probe score, discounted by how sure the measurement is and by the
     * edge's track record (an unknown edge keeps 70 % of its score; a proven one, all of it).
     */
    fun utility(score: Float, samples: Int, reliability: Float): Float = score * confidence(samples) * (0.7f + 0.3f * reliability)

    fun utility(candidate: ScoutCandidate, reliability: Float = 0.5f): Float =
        utility(candidate.score, candidate.samples, reliability)

    /**
     * Whether this candidate can be promoted at startup. A successful latency request alone is only evidence that
     * some traffic answered; promotion also requires a usable download through the same route. Live handoffs apply
     * the stricter [isSafeHandoffEligible] rule and require independently repeated throughput evidence.
     */
    fun isPromotionEligible(candidate: ScoutCandidate): Boolean =
        candidate.ok && candidate.samples > 0 &&
            LinkJudgement.hasUsableDataPlane(candidate.latencyMs, candidate.kbps)

    /** A hot standby (or an ordinary live handoff) needs repeatable speed evidence; emergency recovery is decided separately. */
    fun isSafeHandoffEligible(candidate: ScoutCandidate): Boolean =
        isPromotionEligible(candidate) && candidate.throughputSamples >= SAFE_HANDOFF_MIN_THROUGHPUT_SAMPLES

    /** The switch decision, with everything it was based on so the log can say it in one line. */
    class Decision(
        val switch: Boolean,
        val currentUtility: Float,
        val bestUtility: Float,
        val margin: Float,
        val cost: Float,
        val reason: String,
    ) {
        val explain: String
            get() = "U(cur)=${"%.2f".format(currentUtility)} vs U(best)=${"%.2f".format(bestUtility)} " +
                "(need ≥ ${"%.2f".format(currentUtility * margin + cost)}: margin ×$margin, cost $cost) -> $reason"
    }

    // A switch while the Psiphon chain is up costs the chain its tunnels (it reconnects through the new core).
    private const val CHAIN_SWITCH_COST = 0.10f

    /**
     * Switch only when the candidate's utility clears the live link's by [margin] plus [cost]:
     * a faded link is replaced by anything stronger (margin 1.05, no cost); a healthy one only by a clearly
     * better link (margin 1.2), and while the user is downloading the switch itself costs a short dip, so the bar
     * is higher still — and with the chain up, by [CHAIN_SWITCH_COST] more. The throughput guard stays: the number
     * on the dashboard has to go up, not just the score. Ordinary live handoffs still need two independent downloads;
     * one is sufficient only when there is no current route, or the current route is positively known to be silent or
     * below its quality floor. An unanswered current measurement alone does not qualify. The candidate still needs a
     * usable measured data plane.
     */
    fun decide(
        current: ScoutCandidate?,
        currentSamples: Int,
        best: ScoutCandidate,
        bestSamples: Int,
        bestReliability: Float,
        faded: Boolean,
        busy: Boolean,
        chainUp: Boolean = false,
        allowSingleSampleRecovery: Boolean = false,
    ): Decision {
        val margin = if (faded) 1.05f else 1.2f
        val cost = if (faded) 0f else 0.03f + (if (busy) 0.03f else 0f) + (if (chainUp) CHAIN_SWITCH_COST else 0f)
        val cur = current
        val noLiveRoute = cur == null || !cur.ok
        val bestU = utility(best.score, bestSamples, bestReliability)
        val curU = cur?.takeIf { it.ok }?.let { utility(it.score, currentSamples, 1f) } ?: 0f
        if (!isPromotionEligible(best) || bestSamples <= 0) {
            return Decision(false, curU, bestU, margin, cost, "candidate has no usable data-plane measurement")
        }
        val singleSampleRecovery = cur == null || allowSingleSampleRecovery
        val requiredThroughputSamples = handoffMinimumThroughputSamples(singleSampleRecovery)
        if (best.throughputSamples < requiredThroughputSamples) {
            return Decision(false, curU, bestU, margin, cost, "candidate throughput lacks independent confirmation")
        }
        if (noLiveRoute) {
            val reason = when {
                (cur == null || cur.ok == false) &&
                    best.throughputSamples < SAFE_HANDOFF_MIN_THROUGHPUT_SAMPLES ->
                    "no live link to keep; one usable recovery sample"
                cur?.ok == false && !allowSingleSampleRecovery ->
                    "current measurement inconclusive; two-sample recovery"
                else -> "no live link to keep"
            }
            return Decision(true, 0f, bestU, margin, cost, reason)
        }
        val live = cur ?: return Decision(false, curU, bestU, margin, cost, "no live link to keep")
        val need = curU * margin + cost
        val kbpsMargin = if (faded) 1.0f else 1.25f
        val throughputGuardFailed = live.kbps > 0 && best.kbps > 0 && best.kbps < live.kbps * kbpsMargin
        val clearsSwitchBar = bestU >= need && !throughputGuardFailed
        val reason = when {
            bestU < need -> "not enough gain"
            throughputGuardFailed -> "throughput ${best.kbps} < ${live.kbps} × $kbpsMargin"
            allowSingleSampleRecovery && best.throughputSamples < SAFE_HANDOFF_MIN_THROUGHPUT_SAMPLES ->
                "current path confirmed unsuitable; one usable recovery sample"
            else -> "clearly stronger"
        }
        return Decision(clearsSwitchBar, curU, bestU, margin, cost, reason)
    }

    /**
     * How each signal has been doing. [fires] counts decisions taken on a signal, [productive] those followed by a
     * switch; [misses] counts deaths the agent did not see coming (the heartbeat had to ask). The slow factor rises
     * when the signal cries wolf and the throughput share rises when deaths are missed. Persisted as one line.
     */
    class Tuning(
        var slowFactor: Float = 2.0f,
        var tpDropShare: Float = 0.4f,
        val fires: IntArray = IntArray(4),
        val productive: IntArray = IntArray(4),
        val misses: IntArray = IntArray(4),
    ) {
        fun fired(signal: Int) { fires[signal] += 1 }

        fun outcome(signal: Int, switched: Boolean) {
            if (switched) productive[signal] += 1
            rebalance(signal)
        }

        fun missed(signal: Int) {
            misses[signal] += 1
            if (misses[signal] >= 2) {
                // Deaths were not seen in time: wake up.
                slowFactor = (slowFactor - 0.25f).coerceAtLeast(1.5f)
                tpDropShare = (tpDropShare + 0.1f).coerceAtMost(0.7f)
                misses[signal] = 0
            }
        }

        private fun rebalance(signal: Int) {
            if (signal == SIGNAL_SLOW && fires[signal] >= 4 && productive[signal] < fires[signal] * 0.3f) {
                // Four alarms, barely any of them useful: ask for a clearer rise next time.
                slowFactor = (slowFactor + 0.25f).coerceAtMost(3.5f)
                fires[signal] = 0
                productive[signal] = 0
            }
        }

        fun serialize(): String = "$slowFactor;$tpDropShare;" + (0 until 4).joinToString(";") { "${fires[it]},${productive[it]},${misses[it]}" }

        companion object {
            fun load(context: android.content.Context): Tuning {
                val raw = try { getSettings(PlatformContext(context)).getString(KEY_TUNING, "") } catch (_: Exception) { "" }
                return parse(raw)
            }

            fun parse(raw: String): Tuning {
                val p = raw.split(";")
                if (p.size < 10) return Tuning()
                val t = Tuning(p[0].toFloatOrNull()?.coerceIn(1.5f, 3.5f) ?: 2.0f, p[1].toFloatOrNull()?.coerceIn(0.2f, 0.7f) ?: 0.4f)
                for (i in 0 until 4) {
                    val f = p[2 + i].split(",")
                    if (f.size == 3) {
                        t.fires[i] = f[0].toIntOrNull() ?: 0
                        t.productive[i] = f[1].toIntOrNull() ?: 0
                        t.misses[i] = f[2].toIntOrNull() ?: 0
                    }
                }
                return t
            }
        }
    }

    fun save(context: android.content.Context, memory: Memory, tuning: Tuning) {
        runCatching {
            val settings = getSettings(PlatformContext(context))
            settings.putString(KEY_MEMORY, memory.serialize(System.currentTimeMillis()))
            settings.putString(KEY_TUNING, tuning.serialize())
        }
    }

    /**
     * Slope of the last samples, per sample: the trend of the live link's round trip. Positive = getting slower.
     * Least squares over up to [max] samples; 0 with fewer than three.
     */
    fun trend(samples: List<Int>, max: Int = 6): Float {
        val s = samples.takeLast(max).filter { it > 0 }
        if (s.size < 3) return 0f
        val n = s.size
        val mx = (n - 1) / 2f
        var my = 0f
        for (v in s) my += v
        my /= n
        var num = 0f
        var den = 0f
        for (i in 0 until n) {
            num += (i - mx) * (s[i] - my)
            den += (i - mx) * (i - mx)
        }
        return if (den == 0f) 0f else num / den
    }
}
