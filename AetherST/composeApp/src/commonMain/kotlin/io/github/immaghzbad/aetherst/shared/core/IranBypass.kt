package io.github.immaghzbad.aetherst.shared.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.RoutingMode

/**
 * Iran bypass — three layers that keep Iranian traffic off the tunnel:
 *
 *  1. Domains  — every `.ir` (+ Persian-script IDN TLDs) and ~57k Iranian-hosted names that
 *                 live under foreign TLDs. Fed to the core as `[direct]` name rules; behind the
 *                 TUN the core recovers the name from the mapped-DNS answer or from the TLS
 *                 server name / HTTP Host of the first bytes, so it works for both named and
 *                 bare-IP connections.
 *  2. Networks — ~1.9k IPv4 + ~0.6k IPv6 CIDRs (RIPE country resources + Iranian CDNs). Also
 *                 fed to the core, and on Android 11+ excluded from the TUN at the kernel level
 *                 via `VpnService.Builder.excludeRoute` so the packets never reach user space.
 *  3. Apps     — Iranian app packages are disallowed from the VPN (Android only), so the whole
 *                 app, hard-coded IPs included, uses the real interface.
 *
 * The system list ships as `iran-direct-system.astb` in the platform resources; the user's own
 * domains and apps are merged on top and stay editable in Settings.
 */
object IranBypass {
    const val SYSTEM_RULES_ASSET = "iran-direct-system.astb"
    const val SYSTEM_APPS_ASSET = "iran-apps.txt"

    /** Cached parsed system list: name rules (as written) and networks (raw CIDR strings). */
    private class SystemList(val nameRules: List<String>, val networks: List<String>)

    @Volatile
    private var cachedSystem: SystemList? = null

    fun isEnabled(config: AetherConfig): Boolean = config.iranBypass

    fun isAppsEnabled(config: AetherConfig): Boolean = config.iranBypass && config.iranBypassApps

    /**
     * Lines for the `[direct]` section of the core routing file: the system list (networks,
     * then names) plus the user's custom domains (and their DIRECT routing rules, which
     * previously never reached the core). Each line is already in the core's own entry syntax.
     */
    fun directRuleLines(
        config: AetherConfig,
        readAsset: (String) -> String?
    ): List<String> {
        val out = ArrayList<String>(64)
        config.routingRules
            .filter { it.mode == RoutingMode.DIRECT }
            .forEach { out.add(formatEntry(it.pattern)) }
        if (isEnabled(config)) {
            val list = systemList(readAsset)
            // Networks first: they are the cheapest check in the core's linear scan, and they are the only
            // layer that catches a hard-coded Iranian IP on devices without kernel-level route exclusion.
            list.networks.forEach { out.add("ip:$it") }
            list.nameRules.forEach { out.add(it) }
            config.iranCustomDomains
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .forEach { out.add(formatEntry(it)) }
        }
        return out
    }

    /** IPv4/IPv6 networks (CIDR strings) that should leave via the real interface. */
    fun networks(config: AetherConfig, readAsset: (String) -> String?): List<String> {
        if (!isEnabled(config)) return emptyList()
        return systemList(readAsset).networks
    }

    /** Iranian app packages to exclude from the VPN: system list + user's own. */
    fun packages(config: AetherConfig, readAsset: (String) -> String?): Set<String> {
        if (!isAppsEnabled(config)) return emptySet()
        val result = LinkedHashSet<String>()
        readAsset(SYSTEM_APPS_ASSET)?.lineSequence()?.forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('#')) return@forEach
            if (line.all { it.isLetterOrDigit() || it == '.' || it == '_' }) result.add(line)
        }
        config.iranCustomApps.forEach { pkg ->
            val p = pkg.trim()
            if (p.isNotEmpty()) result.add(p)
        }
        return result
    }

    /** The Iranian reverse-domain prefix: nearly every Iranian app's package starts with it (ir.snapp, ir.tapsi, ir.digikala, ir.farsitel.bazaar). */
    const val IR_PACKAGE_PREFIX = "ir."

    /** True for a package the automatic layer takes out of the tunnel: the user's own app is never touched. */
    fun isAutoIranPackage(pkg: String, selfPackage: String): Boolean =
        pkg.startsWith(IR_PACKAGE_PREFIX) && pkg != selfPackage && pkg.count { it == '.' } >= 2

    private fun systemList(readAsset: (String) -> String?): SystemList {
        cachedSystem?.let { return it }
        val names = ArrayList<String>(60_000)
        val nets = ArrayList<String>(3_000)
        readAsset(SYSTEM_RULES_ASSET)?.lineSequence()?.forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('#') || line.startsWith('[')) return@forEach
            val lower = line.lowercase()
            when {
                lower.startsWith("ip:") -> nets.add(line.substring(3).trim())
                lower == "private" -> Unit // handled by the core's own keyword; not a network
                else -> names.add(lower)
            }
        }
        val list = SystemList(names, nets)
        cachedSystem = list
        return list
    }

    /** Same normalisation the runners apply to user rules: bare names become suffix rules, IPs become `ip:`. */
    fun formatEntry(pattern: String): String {
        val trimmed = pattern.trim().lowercase()
        if (trimmed.startsWith("domain:") || trimmed.startsWith("ip:") ||
            trimmed.startsWith("keyword:") || trimmed.startsWith("regexp:") ||
            trimmed.startsWith("full:") || trimmed == "private"
        ) {
            return trimmed
        }
        val isIp = trimmed.all { it.isDigit() || it == '.' || it == ':' || it == '/' || (it in 'a'..'f') } &&
            (trimmed.contains('.') || trimmed.contains(':'))
        return if (isIp) "ip:$trimmed" else trimmed
    }
}
