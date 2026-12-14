package io.github.immaghzbad.aetherst.core

import java.util.concurrent.ConcurrentHashMap

/**
 * Per-destination memory of which road worked, for the mux (see [SocksMux]).
 *
 * A session can have more than one road to the Internet at a time: the active core route
 * (WireGuard/MASQUE/GOOL/Zero Trust → its configured exit), and the Psiphon chain (its own exit country and its own
 * resolver). The two do not reach the same places equally: a destination that is throttled or reset on one exit
 * may open at once on the other, and the reverse. Before this the road was decided by one rule for every
 * destination (Iranian → core, the rest → the chain) and a site that did not open simply did not open.
 *
 * The memory keys every flow by its destination — the name the engine handed over (HEV's mapdns gives names
 * for nearly everything), or the /24 of an IP literal — and keeps, per road, how the destination fared there:
 * successes, failures, when each last happened, and the smoothed time to first byte. The mux asks [preferred]
 * for the road to try first and tells [record] how it went; [preferred] keeps a destination away from a road
 * that just failed it and favours the one that answered faster when both work. Nothing is measured on purpose:
 * every figure is a by-product of the user's own traffic.
 *
 * With one road the memory is a no-op (the default is returned); it comes alive exactly when a second road is.
 */
class RoadMemory(private val maxDestinations: Int = MAX_DESTINATIONS) {
    class RoadStat {
        var ok: Int = 0
        var fail: Int = 0
        var lastOkAt: Long = 0L
        var lastFailAt: Long = 0L
        /** Failures since the last success on this road (0 when it last worked). */
        var failStreak: Int = 0
        /** Smoothed time to first byte on this road, ms; negative before the first sample. */
        var ttfbMs: Int = -1
        var ttfbSamples: Int = 0
        var bytes: Long = 0L
    }

    private class DestStat {
        val roads: ConcurrentHashMap<Int, RoadStat> = ConcurrentHashMap()
        @Volatile
        var lastAt: Long = 0L
    }

    private val destinations = ConcurrentHashMap<String, DestStat>()
    @Volatile
    private var lastEvictAt = 0L

    /** The key a destination is remembered under. */
    fun key(name: String?, literal: String?): String? {
        val n = name?.trim()?.trimEnd('.')?.lowercase()
        if (!n.isNullOrEmpty()) return n
        val ip = literal?.trim()
        if (ip.isNullOrEmpty()) return null
        val dot = ip.lastIndexOf('.')
        return if (dot > 0 && ip.indexOf(':') < 0) "${ip.substring(0, dot)}.0/24" else ip
    }

    /**
     * The road to try first for this destination. A road that failed it within [failMemoryMs] and has not
     * answered since is left for last; among the rest, a road that has answered at least [TTFB_SAMPLES] times
     * and is [TTFB_EDGE] faster than the default goes first. [default] otherwise — the caller's rule.
     */
    fun preferred(dest: String?, default: Int, roads: Collection<Int>, now: Long, failMemoryMs: Long = FAIL_MEMORY_MS): Int {
        if (roads.size < 2 || dest == null) return default
        val d = destinations[dest] ?: return default
        // One failure is a blip — a single refused CONNECT (a busy core, one lost SYN) must not send a
        // destination to the other road for minutes and give the site a second exit IP. Only a streak of
        // [FAIL_STREAK_FOR_MEMORY] failures keeps it away for [failMemoryMs]; the first is remembered [BLIP_MEMORY_MS].
        val recentFail: (Int) -> Boolean = { r ->
            d.roads[r]?.let {
                it.lastFailAt > it.lastOkAt &&
                    now - it.lastFailAt < (if (it.failStreak >= FAIL_STREAK_FOR_MEMORY) failMemoryMs else BLIP_MEMORY_MS)
            } == true
        }
        val defaultFailed = recentFail(default)
        if (defaultFailed) {
            val other = roads.firstOrNull { it != default && !recentFail(it) }
            if (other != null) return other
            return default
        }
        val defStat = d.roads[default]
        val defTtfb = defStat?.takeIf { it.ttfbSamples >= TTFB_SAMPLES }?.ttfbMs ?: return default
        if (defTtfb < 0) return default
        val faster = roads.filter { it != default }.mapNotNull { d.roads[it] }.filter { it.ttfbSamples >= TTFB_SAMPLES && it.ttfbMs >= 0 }
            .minByOrNull { it.ttfbMs }
        if (faster != null && faster.ttfbMs * TTFB_EDGE < defTtfb) {
            val r = roads.first { d.roads[it] === faster }
            return r
        }
        return default
    }

    /**
     * How a flow to [dest] on [road] went. [ok] is the SOCKS reply (a connection was established through the
     * road); the time to first byte is reported separately by [recordTtfb] once it is known. A success on a road
     * wipes that road's failure streak for the destination; a failure makes the next flow try the other road first.
     */
    fun record(dest: String?, road: Int, ok: Boolean, bytes: Long = 0L, now: Long = System.currentTimeMillis()) {
        if (dest == null) return
        val d = destinations.getOrPut(dest) { DestStat() }
        d.lastAt = now
        val s = d.roads.getOrPut(road) { RoadStat() }
        if (ok) {
            s.ok += 1
            s.lastOkAt = now
            s.failStreak = 0
            s.bytes += bytes
        } else {
            s.fail += 1
            s.failStreak += 1
            s.lastFailAt = now
        }
        evictIfNeeded(now)
    }

    /** The time to first byte of a flow that opened on [road] for [dest]; smoothed with weight 1/3. */
    fun recordTtfb(dest: String, road: Int, ttfbMs: Int, now: Long = System.currentTimeMillis()) {
        if (ttfbMs < 0) return
        val d = destinations[dest] ?: return
        val s = d.roads[road] ?: return
        s.ttfbMs = if (s.ttfbSamples == 0) ttfbMs else (s.ttfbMs * 2 + ttfbMs) / 3
        s.ttfbSamples += 1
        d.lastAt = now
    }

    /**
     * Destinations whose last outcome on [road] was a failure within [failMemoryMs] and that no other live road
     * has answered since — the ones a missing road would rescue (see the mux's rescue callback).
     */
    fun failingOn(road: Int, roads: Collection<Int>, now: Long, failMemoryMs: Long = FAIL_MEMORY_MS): List<String> {
        val out = ArrayList<String>()
        for ((dest, d) in destinations) {
            val s = d.roads[road] ?: continue
            if (s.lastFailAt < s.lastOkAt || now - s.lastFailAt > failMemoryMs) continue
            val saved = roads.any { r -> r != road && (d.roads[r]?.let { it.lastOkAt >= it.lastFailAt && now - it.lastOkAt < failMemoryMs } == true) }
            if (!saved) out += dest
        }
        return out.sortedByDescending { destinations[it]?.lastAt ?: 0L }
    }

    /**
     * True when every road that tried [dest] within [windowMs] ended on a refusal: the destination itself is
     * down (or blocked everywhere), not one road's problem — no side road is raised for it again.
     */
    fun refusedEverywhere(dest: String, now: Long, windowMs: Long): Boolean {
        val d = destinations[dest] ?: return false
        val recent = d.roads.values.filter { now - maxOf(it.lastOkAt, it.lastFailAt) < windowMs }
        return recent.isNotEmpty() && recent.all { it.lastFailAt > it.lastOkAt }
    }

    /** The number of failures in a row on [road] for [dest] since its last success there; 0 when it last worked. */
    fun consecutiveFails(dest: String, road: Int): Int = destinations[dest]?.roads?.get(road)?.failStreak ?: 0

    private fun evictIfNeeded(now: Long) {
        if (destinations.size <= maxDestinations || now - lastEvictAt < EVICT_EVERY_MS) return
        lastEvictAt = now
        // The destinations nobody touched for the longest go first; a busy table keeps its recent ones.
        val stale = destinations.entries.sortedBy { it.value.lastAt }.take(destinations.size - maxDestinations + maxDestinations / 8)
        for (e in stale) destinations.remove(e.key)
    }

    /** Aggregate one-line log summary without printing destination names (which can reveal browsing history). */
    fun summary(roads: Collection<Int>, now: Long): String {
        if (destinations.isEmpty()) return ""
        var ok = 0
        var fail = 0
        for (d in destinations.values) for (r in d.roads.values) { ok += r.ok; fail += r.fail }
        val needingAnotherRoad = roads.flatMap { r -> failingOn(r, roads, now).take(3) }.distinct().size
        return "${destinations.size} destinations, $ok opened, $fail refused" +
            (if (needingAnotherRoad == 0) "" else "; destinations needing another route: $needingAnotherRoad")
    }

    companion object {
        /** A road that failed a destination is avoided for this long, unless it answers the destination again. */
        const val FAIL_MEMORY_MS: Long = 3 * 60_000L
        /** How long a destination stays off a road after its first failure there. */
        const val BLIP_MEMORY_MS: Long = 20_000L
        /** Failures in a row before the long memory ([FAIL_MEMORY_MS]) applies. */
        const val FAIL_STREAK_FOR_MEMORY: Int = 2
        /** Time-to-first-byte samples before a road's speed for a destination counts. */
        const val TTFB_SAMPLES = 3
        /** The other road must be this many times faster (first byte) to go first against the rule. */
        const val TTFB_EDGE = 2
        private const val MAX_DESTINATIONS = 512
        private const val EVICT_EVERY_MS = 30_000L
    }
}
