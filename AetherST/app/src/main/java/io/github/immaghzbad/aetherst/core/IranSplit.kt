package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.core.IranBypass
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.model.RoutingRule

/**
 * Destination test for TCP CONNECT flows in the chain split in [SocksMux]: should this flow use
 * the session core first?
 *
 * Iranian system networks/names and custom Iran domains use the core so its `direct` rules can
 * send them over the real interface. User DIRECT and BLOCK rules also use the core, even when
 * the Iran bypass toggle is off, so the selected chain cannot skip the core's routing policy.
 * Explicit user rules take precedence over the broad Iran lists, so TUNNEL is not forced onto the core.
 *
 * The large, immutable system list is cached once per process; per-config domains and routing rules
 * are compiled into the returned classifier so changing settings cannot reuse stale policy.
 */
object IranSplit {
    @Volatile
    private var cached: Classifier? = null

    /**
     * Returns null when no Iran or user routing policy requires destination-based core selection.
     * A true result means "send through the core"; it does not mean every such destination is Iranian.
     */
    fun classifier(
        config: AetherConfig,
        readAsset: (String) -> String?,
    ): ((String?, String?, Int) -> Boolean)? {
        val iranBypassEnabled = IranBypass.isEnabled(config)
        val system = if (iranBypassEnabled) systemClassifier(readAsset) else null
        val userRules = config.routingRules.takeIf { it.isNotEmpty() }?.let { rules ->
            RoutingEngine(rules.map { it.copy(pattern = IranBypass.formatEntry(it.pattern)) })
        }
        val customDomains = if (iranBypassEnabled && config.iranCustomDomains.isNotEmpty()) {
            RoutingEngine(config.iranCustomDomains.map {
                RoutingRule(IranBypass.formatEntry(it), RoutingMode.DIRECT)
            })
        } else {
            null
        }
        if (system == null && userRules == null && customDomains == null) return null

        return { host, ip, port ->
            val userMode = userRules?.resolve(ip.orEmpty(), port, host, null, null)?.matchedRule?.mode
            when (userMode) {
                RoutingMode.DIRECT, RoutingMode.BLOCK -> true
                RoutingMode.TUNNEL -> false
                null -> {
                    val customDecision = customDomains?.resolve(ip.orEmpty(), port, host, null, null)
                    customDecision?.matchedRule?.mode == RoutingMode.DIRECT || system?.isIranian(host, ip) == true
                }
            }
        }
    }

    private fun systemClassifier(readAsset: (String) -> String?): Classifier {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: build(readAsset).also { cached = it }
        }
    }

    class Classifier internal constructor(
        private val suffixes: Set<String>,
        private val exact: Set<String>,
        private val v4: LongArray,
        private val v6: List<Pair<ByteArray, Int>>,
    ) {
        /** [host] is a lower-case name (null for an IP literal), [ip] a literal (null for a name). */
        fun isIranian(host: String?, ip: String?): Boolean {
            if (host != null) return isIranianName(host)
            if (ip != null) return isIranianAddress(ip)
            return false
        }

        fun isIranianName(name: String): Boolean {
            if (name in exact) return true
            var candidate = name
            while (true) {
                if (candidate in suffixes) return true
                val dot = candidate.indexOf('.')
                if (dot < 0) return false
                candidate = candidate.substring(dot + 1)
            }
        }

        fun isIranianAddress(literal: String): Boolean {
            val v4 = parseIpv4(literal)
            if (v4 != null) return containsV4(v4)
            val bytes = parseIpv6(literal) ?: return false
            return v6.any { (network, prefix) -> matchesV6(network, prefix, bytes) }
        }

        private fun containsV4(value: Long): Boolean {
            // v4 holds [start, end] pairs sorted by start: one binary search over ~1.9k networks.
            var lo = 0
            var hi = v4.size / 2 - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val start = v4[mid * 2]
                val end = v4[mid * 2 + 1]
                if (value < start) hi = mid - 1 else if (value > end) lo = mid + 1 else return true
            }
            return false
        }

        private fun matchesV6(network: ByteArray, prefix: Int, address: ByteArray): Boolean {
            var remaining = prefix
            var i = 0
            while (remaining >= 8) {
                if (network[i] != address[i]) return false
                remaining -= 8
                i++
            }
            if (remaining == 0) return true
            val mask = (0xFF shl (8 - remaining)).toByte()
            return (network[i].toInt() and mask.toInt()) == (address[i].toInt() and mask.toInt())
        }
    }

    private fun build(readAsset: (String) -> String?): Classifier {
        val suffixes = HashSet<String>(60_000)
        val exact = HashSet<String>(256)
        val v4 = ArrayList<Pair<Long, Long>>(2_600)
        val v6 = ArrayList<Pair<ByteArray, Int>>(700)
        // The system list in the core's own entry syntax (see IranBypass): `ip:<cidr>`, `full:<name>`, a bare
        // name (itself and every subdomain), `private` for the local ranges (never a destination here).
        readAsset(IranBypass.SYSTEM_RULES_ASSET)?.lineSequence()?.forEach { raw ->
            val line = raw.trim().lowercase()
            when {
                line.isEmpty() || line.startsWith('#') || line.startsWith('[') -> Unit
                line.startsWith("ip:") -> addNetwork(line.substring(3).trim(), v4, v6)
                line.startsWith("full:") -> exact.add(line.substring(5).trim())
                line == "private" -> Unit
                else -> suffixes.add(line)
            }
        }
        val sorted = v4.sortedBy { it.first }
        val flat = LongArray(sorted.size * 2)
        sorted.forEachIndexed { i, (start, end) ->
            flat[i * 2] = start
            flat[i * 2 + 1] = end
        }
        return Classifier(suffixes, exact, flat, v6)
    }

    private fun addNetwork(cidr: String, v4: MutableList<Pair<Long, Long>>, v6: MutableList<Pair<ByteArray, Int>>) {
        val slash = cidr.lastIndexOf('/')
        if (slash <= 0) return
        val prefix = cidr.substring(slash + 1).toIntOrNull() ?: return
        val base = cidr.substring(0, slash)
        val v4Value = parseIpv4(base)
        if (v4Value != null) {
            if (prefix !in 0..32) return
            val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
            val start = v4Value and mask
            val end = start or (0xFFFFFFFFL and mask.inv())
            v4.add(start to end)
            return
        }
        val bytes = parseIpv6(base) ?: return
        if (prefix !in 0..128) return
        v6.add(bytes to prefix)
    }

    /** Unsigned 32-bit value of a dotted literal, null when it is not one. */
    internal fun parseIpv4(literal: String): Long? {
        val parts = literal.split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (p in parts) {
            if (p.isEmpty() || p.length > 3 || p.any { it !in '0'..'9' }) return null
            val n = p.toIntOrNull() ?: return null
            if (n > 255) return null
            value = (value shl 8) or n.toLong()
        }
        return value
    }

    /**
     * 16 bytes of a colon-hex literal, null when it is not one. Parsed here rather than through InetAddress:
     * that resolver hands anything it cannot read to the DNS, and a typo in a rule list must never cost a query.
     */
    internal fun parseIpv6(literal: String): ByteArray? {
        if (literal.isEmpty() || !literal.contains(':')) return null
        val lower = literal.lowercase()
        if (lower.any { it !in "0123456789abcdef:." }) return null
        val compressed = lower.indexOf("::")
        if (compressed >= 0 && lower.indexOf("::", compressed + 1) >= 0) return null
        val head = groupBytes(if (compressed >= 0) lower.substring(0, compressed) else lower) ?: return null
        val tail = if (compressed < 0) null else (groupBytes(lower.substring(compressed + 2)) ?: return null)
        if (tail == null) return if (head.size == 16) head else null
        // "::" stands for at least one zero group.
        if (head.size + tail.size > 15) return null
        val out = ByteArray(16)
        System.arraycopy(head, 0, out, 0, head.size)
        System.arraycopy(tail, 0, out, 16 - tail.size, tail.size)
        return out
    }

    /** The groups of one side of "::" as bytes (empty text = none); a dotted quad may close the side. */
    private fun groupBytes(text: String): ByteArray? {
        if (text.isEmpty()) return ByteArray(0)
        val parts = text.split(':')
        if (parts.any { it.isEmpty() }) return null
        val out = ByteArray(16)
        var pos = 0
        for ((i, g) in parts.withIndex()) {
            if (g.contains('.')) {
                if (i != parts.size - 1 || pos > 12) return null
                val v4 = parseIpv4(g) ?: return null
                for (b in 0 until 4) out[pos + b] = ((v4 ushr (24 - 8 * b)) and 0xFF).toByte()
                return out.copyOf(pos + 4)
            }
            if (g.length !in 1..4 || pos > 14) return null
            val v = g.toIntOrNull(16) ?: return null
            out[pos] = (v ushr 8).toByte()
            out[pos + 1] = v.toByte()
            pos += 2
        }
        return out.copyOf(pos)
    }
}
