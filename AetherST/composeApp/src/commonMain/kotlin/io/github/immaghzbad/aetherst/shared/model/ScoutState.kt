package io.github.immaghzbad.aetherst.shared.model

/**
 * Phase of the "best & strongest connection" scout.
 *
 * The scout runs on Android only. BEFORE each strong-mode connect it compares a bounded set of compatible
 * protocols, transports, edges and configured upstream paths ([ScoutPhase.SEARCHING]) and the tunnel is raised
 * on the winner ([ScoutPhase.LOCKED]); afterwards it re-checks the link and can switch to a clearly stronger route
 * without dropping the tunnel ([ScoutPhase.KEEPING]/[ScoutPhase.SWITCHING]).
 */
enum class ScoutPhase { IDLE, SEARCHING, SWITCHING, LOCKED, KEEPING }

/** One measured route: a protocol/transport on a specific edge and direct or configured-upstream path. */
data class ScoutCandidate(
    /** Human label, e.g. "WireGuard" or "MASQUE H2". */
    val label: String,
    /** Edge address the core was started on, "ip:port", or "auto" for a protocol-managed route. */
    val endpoint: String,
    /** Protocol id the core understands: "wg", "masque", "gool" or "zero_trust". */
    val protocol: String,
    /** Carrier: "h2", "h3" or "udp". */
    val transport: String,
    /** Route path: "direct" or "upstream" (a configured SOCKS/HTTP proxy); contains no proxy URL or credentials. */
    val path: String = "direct",
    /** Best of three request round-trips through the link, -1 when it never answered. */
    val latencyMs: Int = -1,
    /** Throughput of a short download through the link, kbit/s, -1 when unknown. */
    val kbps: Int = -1,
    /** 0..1 — throughput weighted above latency. */
    val score: Float = 0f,
    /** Whether the core came up on this candidate at all. */
    val ok: Boolean = false,
    /** Marks the link the tunnel is currently running on. */
    val isCurrent: Boolean = false,
    /** How many latency requests the measurement rests on (1..3); this is not the throughput-download count. */
    val samples: Int = 1,
    /** How many successful, independent HTTP downloads produced [kbps]. */
    val throughputSamples: Int = 0,
)

/** One point of the agent's live history: the round trip of a tick, and the throughput when one was taken. */
data class ScoutSample(val t: Long, val rttMs: Int, val kbps: Int = -1)

/**
 * What the flagship/strong-mode measurement found for the live session, shown on the dashboard as
 * "exit country — ping — speed": the numbers are measured through the tunnel the user actually has.
 */
data class FastestResult(
    /** "edge" = the active core route's direct exit, "psiphon" = the Psiphon chain's exit. */
    val source: String,
    /** Exit country code (ISO-3166, e.g. "DE"), empty when the lookup failed. */
    val countryCode: String,
    /** Exit IP, empty when unknown. */
    val ip: String = "",
    /** Median HTTP round-trip through the link, ms. */
    val pingMs: Int,
    /** Short download through the link, kbit/s (-1 when it failed). */
    val kbps: Int,
    /** The same measurement through the direct core alone while the Psiphon chain is on (-1 = not measured). */
    val directPingMs: Int = -1,
    val directKbps: Int = -1,
)

/** Snapshot of the scout, published to the dashboard card. */
data class ScoutState(
    val phase: ScoutPhase = ScoutPhase.IDLE,
    /** Progress of the deep search, 0..1. */
    val progress: Float = 0f,
    /** Candidates measured so far in the current pass. */
    val tested: Int = 0,
    /** Candidates planned for the current pass. */
    val total: Int = 0,
    /** Results of the current pass, in measurement order. */
    val candidates: List<ScoutCandidate> = emptyList(),
    /** Measurement of the link the tunnel was on when the pass started. */
    val current: ScoutCandidate? = null,
    /** Winner of the last pass (null when nothing beat the current link). */
    val best: ScoutCandidate? = null,
    /** Link the tunnel is running on right now (after a switch). */
    val activeLink: ScoutCandidate? = null,
    /** Seconds until the next background check, 0 while searching or idle. */
    val nextCheckInSeconds: Int = 0,
    /** Number of seamless switches made this session. */
    val switches: Int = 0,
    /** Wall-clock length of the last deep search. */
    val lastDurationMs: Long = 0L,
    /** The last background check found the live link faded (not answering, weak, or well below what it delivered when it was
     *  locked on): the scout searches wider and with a lower bar until a stronger link takes over. */
    val linkWeak: Boolean = false,
    /** The agent's last round trip through the user's own port, -1 before the first tick. */
    val liveRttMs: Int = -1,
    /** Why the agent last searched — a code the card translates: silent, slow, throughput, heartbeat, scheduled, chain, switch_failed. */
    val agentReason: String? = null,
    /** Searches the agent ran this session. */
    val agentChecks: Int = 0,
    /** The agent's escalation level for the next search: 0 light, 1 normal, 2 wide (a faded link nothing replaced). */
    val agentLevel: Int = 0,
    /** The agent's live history of the link (newest last), for the layered chart. */
    val history: List<ScoutSample> = emptyList(),
    /** Edges the agent remembers from earlier sessions, and how many of them proved themselves (≥ 2 hits, no streak). */
    val memoryEdges: Int = 0,
    val memoryProven: Int = 0,
)
