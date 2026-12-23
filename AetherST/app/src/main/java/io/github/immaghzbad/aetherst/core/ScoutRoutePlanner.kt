package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate

/**
 * Builds a small, balanced set of comparable routes for the scout and applies the exact route it measured.
 *
 * A route is protocol + transport + edge + its configured upstream-proxy path. The path tag deliberately does not
 * contain the proxy URL: upstream URLs can include credentials and must never become part of a saved route key.
 */
internal object ScoutRoutePlanner {
    const val DIRECT_PATH = "direct"
    const val UPSTREAM_PATH = "upstream"
    const val AUTO_ENDPOINT = "auto"

    private const val EDGE_PLACEHOLDER = "edge"

    private data class Slot(
        val protocol: String,
        val transport: String,
        val port: Int,
        val label: String,
        val path: String,
        val pinned: Boolean = true,
    )

    private data class Family(
        val protocol: String,
        val transport: String,
        val path: String,
        val fresh: List<ScoutCandidate>,
    ) {
        val key: String = familyKey(protocol, transport, path)
    }

    /** Cloudflare WARP edge addresses. Distinct addresses are used across a wave to limit shared-edge contention. */
    val edgeIps: List<String> = listOf(
        "162.159.192.1", "188.114.96.1", "162.159.193.1", "188.114.97.1", "162.159.195.1", "188.114.98.1",
        "162.159.192.5", "188.114.99.1", "162.159.193.5", "162.159.204.1", "162.159.195.5", "188.114.96.5",
        "188.114.97.250", "162.159.204.5", "188.114.98.5", "188.114.99.5",
    )

    fun pathFor(config: AetherConfig): String =
        if (config.upstreamProxyEnabled && config.upstreamProxy.isNotBlank()) UPSTREAM_PATH else DIRECT_PATH

    fun normalizePath(path: String): String =
        if (path.equals(UPSTREAM_PATH, ignoreCase = true)) UPSTREAM_PATH else DIRECT_PATH

    fun routeKey(candidate: ScoutCandidate): String =
        routeKey(candidate.protocol, candidate.transport, candidate.path, candidate.endpoint)

    fun routeKey(protocol: String, transport: String, path: String, endpoint: String): String =
        "${normalizeProtocol(protocol)}|${transport.trim().lowercase()}|${normalizePath(path)}|${endpoint.trim().lowercase()}"

    fun familyKey(candidate: ScoutCandidate): String =
        familyKey(candidate.protocol, candidate.transport, candidate.path)

    fun familyKey(protocol: String, transport: String, path: String): String =
        "${normalizeProtocol(protocol)}|${transport.trim().lowercase()}|${normalizePath(path)}"

    private fun normalizeProtocol(value: String): String =
        parseProtocol(value)?.name?.lowercase() ?: value.trim().lowercase()

    fun parseProtocol(value: String): AetherProtocol? {
        val normalized = value.trim()
        return AetherProtocol.entries.firstOrNull {
            it.name.equals(normalized, ignoreCase = true) || it.rawValue.equals(normalized, ignoreCase = true)
        }
    }

    /** True only for credentials a probe can use without prompting the user for an interactive email code. */
    fun hasNonInteractiveZeroTrustAuth(config: AetherConfig): Boolean {
        if (!config.ztStaySignedIn || config.teamName.isBlank()) return false
        val serviceToken = config.accessId.isNotBlank() && config.accessSecret.isNotBlank() &&
            config.accessToken.isBlank() && config.accessEmail.isBlank()
        val accessToken = config.accessToken.isNotBlank() && config.accessId.isBlank() &&
            config.accessSecret.isBlank() && config.accessEmail.isBlank() &&
            (config.ztTokenExpiry == 0L || config.ztTokenExpiry > System.currentTimeMillis())
        return serviceToken || accessToken
    }

    /**
     * Compatibility for a remembered or freshly planned route. A saved route is re-measured under the current
     * settings; it is never trusted as a result just because it was fast on an earlier network.
     */
    fun supportsCandidate(
        config: AetherConfig,
        candidate: ScoutCandidate,
        allowedPaths: Set<String> = setOf(pathFor(config)),
    ): Boolean {
        val protocol = parseProtocol(candidate.protocol) ?: return false
        if (protocol !in compatibleProtocols(config)) return false
        if (!candidate.path.equals(DIRECT_PATH, ignoreCase = true) && !candidate.path.equals(UPSTREAM_PATH, ignoreCase = true)) return false
        val path = normalizePath(candidate.path)
        if (allowedPaths.none { normalizePath(it) == path }) return false
        val upstream = path == UPSTREAM_PATH
        if (upstream && (!config.upstreamProxyEnabled || config.upstreamProxy.isBlank())) return false
        if (candidate.endpoint != AUTO_ENDPOINT && !candidate.endpoint.contains(":")) return false
        if (candidate.endpoint == AUTO_ENDPOINT && protocol != AetherProtocol.ZERO_TRUST) return false

        val transport = candidate.transport.trim().lowercase()
        return when (protocol) {
            AetherProtocol.WG -> !upstream && transport == "udp"
            AetherProtocol.MASQUE -> transport in setOf("h2", "h3") && (!upstream || transport == "h2")
            AetherProtocol.GOOL -> transport in setOf("h2", "h3") && (!upstream || transport == "h2")
            AetherProtocol.ZERO_TRUST -> hasNonInteractiveZeroTrustAuth(config) &&
                transport in setOf("h2", "h3") && (!upstream || transport == "h2")
        }
    }

    /** Candidate protocols that the current session settings can safely retain across a core switch. */
    fun compatibleProtocols(config: AetherConfig): List<AetherProtocol> {
        if (config.torEnabled || config.cloakEnabled || config.mimEnabled || config.psiphonOnly) return emptyList()
        if (config.psiphonEnabled) {
            if (config.chainProvider != io.github.immaghzbad.aetherst.shared.model.ChainProvider.PSIPHON) return emptyList()
            // The existing chain lifecycle is make-before-break only for these two core-under-chain routes.
            return if (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL) {
                listOf(AetherProtocol.WG, AetherProtocol.GOOL)
            } else emptyList()
        }
        return buildList {
            add(AetherProtocol.WG)
            add(AetherProtocol.MASQUE)
            add(AetherProtocol.GOOL)
            if (hasNonInteractiveZeroTrustAuth(config)) add(AetherProtocol.ZERO_TRUST)
        }
    }

    /** Balanced ordering gives every compatible protocol/transport family an early measurement. */
    fun buildCandidates(
        config: AetherConfig,
        seeds: List<ScoutCandidate>,
        shuffledIps: List<String>,
        maxCandidates: Int,
        preferredProtocol: String = config.protocol.name.lowercase(),
        preferredTransport: String = preferredTransport(config),
    ): List<ScoutCandidate> {
        if (maxCandidates <= 0 || shuffledIps.isEmpty()) return emptyList()

        // Keep the configured transport path intact. A proxy or chain is a user-selected privacy/routing choice,
        // not an optimization dimension the scout may silently turn off.
        val paths = listOf(pathFor(config))
        val compatible = compatibleProtocols(config)
        val orderedFamilies = interleaveFamilies(
            paths.map { path ->
                familiesFor(path, compatible).sortedBy { family ->
                    familyPriority(family, preferredProtocol, preferredTransport, path)
                }
            },
        )

        var ipIndex = 0
        val freshByFamily = orderedFamilies.map { family ->
            family.copy(
                fresh = family.fresh.map { candidate ->
                    if (candidate.endpoint.startsWith("$EDGE_PLACEHOLDER:")) {
                        val port = candidate.endpoint.substringAfter(":")
                        val ip = shuffledIps[ipIndex % shuffledIps.size]
                        ipIndex += 1
                        candidate.copy(endpoint = "$ip:$port")
                    } else candidate
                },
            )
        }
        val allowedPaths = paths.toSet()
        // A user-pinned endpoint is a configured route, not a disposable scan hint. Re-measure it in its own
        // family before filling the rest of that family with the default edge pool.
        val seedsByFamily = (listOf(currentCandidate(config)) + seeds)
            .filter { supportsCandidate(config, it, allowedPaths) }
            .distinctBy(::routeKey)
            .groupBy(::familyKey)

        // A remembered candidate replaces the first fresh candidate in its family. The route families remain
        // interleaved, so a stale memory cannot starve a protocol that has never been tried on this device.
        val queues = freshByFamily.map { family ->
            val remembered = seedsByFamily[family.key].orEmpty()
            val fresh = family.fresh.filter { freshCandidate -> remembered.none { routeKey(it) == routeKey(freshCandidate) } }
            (remembered + fresh).distinctBy(::routeKey)
        }
        return interleaveCandidates(queues).take(maxCandidates)
    }

    /** A live protocol change is safe only when the controller has a make-before-break path for the tunnel. */
    fun canSwitchLive(config: AetherConfig, candidate: ScoutCandidate, makeBeforeBreakAvailable: Boolean): Boolean {
        val protocol = parseProtocol(candidate.protocol) ?: return false
        return supportsCandidate(config, candidate) && (makeBeforeBreakAvailable || protocol == config.protocol)
    }

    /** Apply the measured route to a session/probe config, including the pinned inner GOOL hop. */
    fun applyCandidate(config: AetherConfig, candidate: ScoutCandidate): AetherConfig? {
        val path = normalizePath(candidate.path)
        if (path != pathFor(config) || !supportsCandidate(config, candidate, setOf(path))) return null
        val protocol = parseProtocol(candidate.protocol) ?: return null
        val pinned = candidate.endpoint != AUTO_ENDPOINT
        val goolPinned = pinned && protocol == AetherProtocol.GOOL
        val preserveZeroTrustPeer = protocol == AetherProtocol.ZERO_TRUST && config.protocol == AetherProtocol.ZERO_TRUST

        return config.copy(
            protocol = protocol,
            h2Mode = candidate.transport.equals("h2", ignoreCase = true),
            // Keep the user's MASQUE preferences intact while another protocol is active; the runner gates them
            // to MASQUE/H2, so a later compatible switch can restore them without retaining hidden temporary state.
            h2Fragment = config.h2Fragment,
            echEnabled = config.echEnabled,
            peer = when {
                goolPinned -> ""
                pinned && protocol != AetherProtocol.ZERO_TRUST -> candidate.endpoint
                preserveZeroTrustPeer -> config.peer
                else -> ""
            },
            // Keep inactive protocols' endpoint preferences in the temporary session config so a later live switch
            // can restore them. GOOL's manually configured inner hop wins; otherwise pin a deterministic second hop.
            wgPeer = if (pinned && protocol == AetherProtocol.WG) candidate.endpoint else config.wgPeer,
            wiwOuter = if (goolPinned) candidate.endpoint else config.wiwOuter,
            wiwInner = if (goolPinned) config.wiwInner.ifBlank { innerHopFor(candidate.endpoint) } else config.wiwInner,
            wiwScan = config.wiwScan,
            upstreamProxyEnabled = path == UPSTREAM_PATH,
            // Preserve the configured proxy string while an automatically-selected direct path is active. It stays
            // disabled in the core but is available for later route comparisons without copying it into UI/log text.
            upstreamProxy = config.upstreamProxy,
        )
    }

    /** Candidate representing the live/configured route, including a best-effort edge from the core. */
    fun currentCandidate(config: AetherConfig, reportedEdge: String? = null): ScoutCandidate {
        val protocol = config.protocol
        val endpoint = when (protocol) {
            AetherProtocol.WG -> reportedEdge?.takeIf { it.isNotBlank() }
                ?: config.wgPeer.ifBlank { config.peer }.ifBlank { AUTO_ENDPOINT }
            AetherProtocol.GOOL -> config.wiwOuter.ifBlank { reportedEdge.orEmpty() }
                .ifBlank { config.wgPeer.ifBlank { config.peer } }.ifBlank { AUTO_ENDPOINT }
            AetherProtocol.MASQUE -> config.peer.ifBlank { AUTO_ENDPOINT }
            AetherProtocol.ZERO_TRUST -> config.peer.takeIf { it.contains(":") } ?: AUTO_ENDPOINT
        }
        val transport = when (protocol) {
            AetherProtocol.WG -> "udp"
            AetherProtocol.MASQUE, AetherProtocol.GOOL, AetherProtocol.ZERO_TRUST -> if (config.h2Mode) "h2" else "h3"
        }
        val label = when (protocol) {
            AetherProtocol.WG -> "WireGuard"
            AetherProtocol.MASQUE -> if (config.h2Mode) "MASQUE H2" else "MASQUE H3"
            AetherProtocol.GOOL -> if (config.h2Mode) "GOOL H2" else "GOOL H3"
            AetherProtocol.ZERO_TRUST -> "Zero Trust"
        }
        return ScoutCandidate(
            label = label,
            endpoint = endpoint,
            protocol = protocol.name.lowercase(),
            transport = transport,
            path = pathFor(config),
        )
    }

    fun innerHopFor(outer: String): String {
        val outerIp = outer.substringBefore(":")
        val port = outer.substringAfter(":", "2408")
        val idx = edgeIps.indexOf(outerIp).let { if (it < 0) 0 else it }
        val ip = edgeIps[(idx + 1) % edgeIps.size]
        return "$ip:$port"
    }

    private fun familiesFor(path: String, compatible: List<AetherProtocol>): List<Family> {
        val upstream = normalizePath(path) == UPSTREAM_PATH
        val groups = ArrayList<List<Slot>>()
        if (!upstream && AetherProtocol.WG in compatible) groups += wgSlots(4, path)
        if (AetherProtocol.MASQUE in compatible) {
            if (upstream) {
                groups += slots("masque", "h2", 443, "MASQUE H2", 6, path)
            } else {
                groups += slots("masque", "h2", 443, "MASQUE H2", 3, path)
                groups += slots("masque", "h3", 443, "MASQUE H3", 3, path)
            }
        }
        if (AetherProtocol.GOOL in compatible) {
            if (upstream) {
                groups += slots("gool", "h2", 443, "GOOL H2", 4, path)
            } else {
                groups += slots("gool", "h2", 443, "GOOL H2", 2, path)
                groups += slots("gool", "h3", 443, "GOOL H3", 2, path)
            }
        }
        if (AetherProtocol.ZERO_TRUST in compatible) {
            if (upstream) {
                groups += zeroTrustSlots("h2", path)
            } else {
                groups += zeroTrustSlots("h2", path)
                groups += zeroTrustSlots("h3", path)
            }
        }
        return groups.mapNotNull { slots ->
            val first = slots.firstOrNull() ?: return@mapNotNull null
            val fresh = slots.map { slot ->
                val endpoint = if (slot.pinned) "$EDGE_PLACEHOLDER:${slot.port}" else AUTO_ENDPOINT
                ScoutCandidate(
                    label = slot.label,
                    endpoint = endpoint,
                    protocol = slot.protocol,
                    transport = slot.transport,
                    path = slot.path,
                )
            }
            Family(first.protocol, first.transport, first.path, fresh)
        }
    }

    private fun zeroTrustSlots(transport: String, path: String): List<Slot> = listOf(
        Slot(
            protocol = "zero_trust",
            transport = transport,
            port = 443,
            label = "Zero Trust ${transport.uppercase()}",
            path = path,
            pinned = false,
        ),
    )

    private fun familyPriority(family: Family, protocol: String, transport: String, path: String): Int {
        val pathPenalty = if (normalizePath(family.path) == normalizePath(path)) 0 else 20
        val protocolPenalty = if (family.protocol.equals(protocol, ignoreCase = true)) 0 else 5
        val transportPenalty = if (family.transport.equals(transport, ignoreCase = true)) 0 else 1
        return pathPenalty + protocolPenalty + transportPenalty
    }

    private fun preferredTransport(config: AetherConfig): String = when (config.protocol) {
        AetherProtocol.WG -> "udp"
        else -> if (config.h2Mode) "h2" else "h3"
    }

    private fun wgSlots(n: Int, path: String): List<Slot> =
        List(n) { i -> Slot("wg", "udp", WG_PORTS[(i / 3).coerceAtMost(WG_PORTS.lastIndex)], "WireGuard", path) }

    private fun slots(protocol: String, transport: String, port: Int, label: String, n: Int, path: String): List<Slot> =
        List(n) { Slot(protocol, transport, port, label, path) }

    private fun interleaveFamilies(groups: List<List<Family>>): List<Family> {
        val out = ArrayList<Family>()
        val max = groups.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) for (group in groups) if (i < group.size) out += group[i]
        return out
    }

    private fun interleaveCandidates(queues: List<List<ScoutCandidate>>): List<ScoutCandidate> {
        val out = ArrayList<ScoutCandidate>()
        val max = queues.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) for (queue in queues) if (i < queue.size) out += queue[i]
        return out
    }

    private val WG_PORTS = listOf(2408, 1701, 4500, 880, 908, 854, 500, 955)
}
