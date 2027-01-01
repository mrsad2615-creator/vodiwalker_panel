package io.github.immaghzbad.aetherst.core

import java.util.Locale

/**
 * Hostname blocklist for ads and trackers, sized for lists of 100k+ entries.
 *
 * Each lookup walks the label suffixes of the queried host from the most specific to the least
 * specific (`a.b.example.com`, `b.example.com`, `example.com`, `com`) and does one hash lookup per
 * suffix. The first suffix found decides: an allowlisted suffix wins over a blocked one at the same
 * or a less specific level, so `allow.example.com` stays reachable under a blocked `example.com`.
 *
 * This replaces a linear scan over every rule (see RoutingEngine.matchDomainRules), which costs
 * O(rules) per DNS query and is too slow for lists of this size.
 */
class AdBlockMatcher private constructor(
    private val blocked: Set<String>,
    private val allowed: Set<String>,
) {
    /** True when [host] (or one of its parent domains) is blocked and no more specific allow rule applies. */
    fun isBlocked(host: String): Boolean {
        val name = normalizeHost(host) ?: return false
        if (blocked.isEmpty()) return false
        var start = 0
        while (start < name.length) {
            val suffix = name.substring(start)
            if (suffix in allowed) return false
            if (suffix in blocked) return true
            val dot = name.indexOf('.', start)
            if (dot < 0) break
            start = dot + 1
        }
        return false
    }

    val blockedCount: Int get() = blocked.size

    /** Every blocked domain (no allow rules applied here). Used to write the core's [block] section. */
    fun domains(): Sequence<String> = blocked.asSequence()
    val allowedCount: Int get() = allowed.size

    companion object {
        val EMPTY = AdBlockMatcher(emptySet(), emptySet())

        fun build(lines: Sequence<String>): AdBlockMatcher {
            val blocked = HashSet<String>()
            val allowed = HashSet<String>()
            for (raw in lines) {
                val rule = AdBlockListParser.parseLine(raw) ?: continue
                if (rule.allow) allowed += rule.domain else blocked += rule.domain
            }
            return AdBlockMatcher(blocked, allowed)
        }

        fun build(lines: Iterable<String>): AdBlockMatcher = build(lines.asSequence())

        /** Lowercases, strips a trailing dot, and rejects anything that is not a plain hostname. */
        internal fun normalizeHost(host: String): String? {
            val name = host.trim().trimEnd('.').lowercase(Locale.ROOT)
            if (name.isEmpty() || name.length > 253) return null
            if (name.startsWith(".") || name.contains("..")) return null
            return name
        }
    }
}

/**
 * Reads the three list shapes that matter for hostname blocking:
 *
 * - hosts: `0.0.0.0 ads.example.com` or `127.0.0.1 ads.example.com`
 * - domain list: `ads.example.com`
 * - ABP-style domain rule: `||ads.example.com^` (only the plain form; rules with `$options`, paths,
 *   wildcards, or regular expressions are skipped, because they cannot be applied to a hostname alone)
 *
 * Comments (`#`, `!`) and blank lines are ignored. An ABP exception `@@||domain^` becomes an allow rule.
 */
object AdBlockListParser {
    data class Rule(val domain: String, val allow: Boolean)

    private val domainPattern = Regex("^[a-z0-9_-]+(\\.[a-z0-9_-]+)+$")
    private val localNames = setOf("localhost", "localhost.localdomain", "local", "broadcasthost", "ip6-localhost", "ip6-loopback")

    fun parseLine(raw: String): Rule? {
        var line = raw.trim()
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) return null
        // Inline comments in hosts files: "0.0.0.0 ads.example.com # tracker"
        val hash = line.indexOf('#')
        if (hash >= 0) line = line.substring(0, hash).trim()
        if (line.isEmpty()) return null

        var allow = false
        if (line.startsWith("@@")) {
            allow = true
            line = line.removePrefix("@@")
        }

        if (line.startsWith("||")) {
            val body = line.removePrefix("||")
            // Plain form only: "domain^" with nothing after the separator.
            if (!body.endsWith("^")) return null
            val domain = body.dropLast(1)
            return toRule(domain, allow)
        }

        val parts = line.split(Regex("\\s+"))
        val candidate = when (parts.size) {
            1 -> parts[0].removePrefix("*.")
            2 -> if (isAddress(parts[0])) parts[1] else return null
            else -> return null
        }
        if (allow) return null // hosts-format allow rules do not exist
        return toRule(candidate, false)
    }

    private fun toRule(domain: String, allow: Boolean): Rule? {
        val name = AdBlockMatcher.normalizeHost(domain) ?: return null
        if (name in localNames) return null
        if (!domainPattern.matches(name)) return null
        return Rule(name, allow)
    }

    private fun isAddress(token: String): Boolean =
        token == "0.0.0.0" || token == "127.0.0.1" || token == "::" || token == "::1"
}
