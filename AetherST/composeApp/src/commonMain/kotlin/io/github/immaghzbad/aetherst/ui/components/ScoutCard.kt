package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.immaghzbad.aetherst.shared.i18n.AppStrings
import io.github.immaghzbad.aetherst.shared.i18n.LocalAppStrings
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import io.github.immaghzbad.aetherst.shared.model.ScoutPhase
import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import io.github.immaghzbad.aetherst.shared.ui.theme.Design

private val ScoutSecondary = Color(0xFF9A9CA6)
private val ScoutGreen = Color(0xFF3CCF7A)
private val ScoutAmber = Color(0xFFF2B544)
private val ScoutInactive = Color(0xFF2A2E37)

/** Scheduled re-search intervals offered for the best-connection mode, in minutes (the agent itself reacts at once). */
val ScoutIntervalOptions: List<Int> = listOf(30, 60)

/** "30 min" / "1 h" for an interval option. */
fun scoutIntervalLabel(minutes: Int, strings: AppStrings): String =
    if (minutes >= 60 && minutes % 60 == 0) strings.HOURS_SHORT.replace("{n}", (minutes / 60).toString()) else strings.MINUTES_SHORT.replace("{n}", minutes.toString())

/**
 * Dashboard card for the "best & strongest connection" scout. Shows the bounded compatible-route
 * comparison as it happens (radar, progress, live measurements), the active route afterwards and
 * the countdown to the next optional scheduled check. The switch turns the whole mode on or off. Reads the scout state
 * itself: a probe result updates this card only, never the dashboard that hosts it.
 */
@Composable
fun BestConnectionCard(
    config: AetherConfig,
    onToggle: (Boolean) -> Unit,
    onIntervalChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scaleFactor: Float = 1f,
) {
    val strings = LocalAppStrings.current
    val s = scaleFactor
    val state = Bridge.scoutState.collectAsState().value
    val phase = state?.phase ?: ScoutPhase.IDLE
    val searching = phase == ScoutPhase.SEARCHING
    val switching = phase == ScoutPhase.SWITCHING
    // The live link faded at the last check: the card says so (amber) and the countdown ring turns amber with it.
    val weak = state?.linkWeak == true && (phase == ScoutPhase.KEEPING || phase == ScoutPhase.LOCKED)

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("best_connection_card"),
        glowColor = if (searching || switching) Design.accent else null,
        elevation = 16.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding((14 * s).dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScoutBadge(
                    lit = searching || switching,
                    tracking = phase == ScoutPhase.KEEPING || phase == ScoutPhase.LOCKED,
                    weak = weak,
                    intervalSec = config.bestConnectionIntervalMin.coerceIn(30, 60) * 60,
                    fallbackSeconds = state?.nextCheckInSeconds ?: 0,
                    s = s,
                )
                Spacer(modifier = Modifier.width((10 * s).dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.BEST_CONNECTION,
                        fontWeight = FontWeight.SemiBold,
                        color = Design.white,
                        fontSize = (13 * s).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when (phase) {
                            ScoutPhase.SEARCHING -> strings.BEST_CONN_SEARCHING
                            ScoutPhase.SWITCHING -> strings.BEST_CONN_SWITCHING
                            ScoutPhase.LOCKED -> strings.BEST_CONN_LOCKED
                            ScoutPhase.KEEPING -> if (weak) strings.BEST_CONN_WEAK else strings.BEST_CONN_KEEPING
                            ScoutPhase.IDLE -> strings.BEST_CONN_IDLE
                        },
                        color = when (phase) {
                            ScoutPhase.SEARCHING, ScoutPhase.SWITCHING -> Design.accent
                            ScoutPhase.LOCKED -> ScoutGreen
                            ScoutPhase.KEEPING -> if (weak) ScoutAmber else ScoutGreen
                            ScoutPhase.IDLE -> ScoutSecondary
                        },
                        fontSize = (10.5 * s).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width((8 * s).dp))
                Switch(
                    checked = config.strongConnection,
                    onCheckedChange = onToggle,
                    modifier = Modifier
                        .testTag("best_connection_switch")
                        .graphicsLayer {
                            scaleX = s * 0.9f
                            scaleY = s * 0.9f
                        },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ScoutGreen,
                        checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = ScoutInactive,
                        uncheckedBorderColor = Color.Transparent,
                    ),
                )
            }

            AnimatedContent(
                targetState = phase,
                // A new phase rises into place (fade + 6 dp slide) instead of cutting in.
                transitionSpec = { (fadeIn(tween(260)) + slideInHorizontally(tween(300)) { it / 12 }) togetherWith fadeOut(tween(160)) },
                label = "scoutPhase",
                modifier = Modifier.fillMaxWidth(),
            ) { p ->
                Column(modifier = Modifier.fillMaxWidth().padding(top = (12 * s).dp)) {
                    when (p) {
                        ScoutPhase.IDLE -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = strings.BEST_CONNECTION_INTERVAL,
                                    color = ScoutSecondary,
                                    fontSize = (11 * s).sp,
                                    maxLines = 1,
                                )
                                val idx = ScoutIntervalOptions.indexOf(config.bestConnectionIntervalMin).let { if (it < 0) 0 else it }
                                CompactSegmented(
                                    options = ScoutIntervalOptions.map { scoutIntervalLabel(it, strings) },
                                    selectedIndex = idx,
                                    onSelect = { i -> onIntervalChange(ScoutIntervalOptions[i]) },
                                )
                            }
                            Spacer(modifier = Modifier.height((8 * s).dp))
                            Text(
                                text = strings.BEST_CONN_DATA_NOTE,
                                color = ScoutSecondary.copy(alpha = 0.85f),
                                fontSize = (10 * s).sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ScoutPhase.SEARCHING -> {
                            val st = state
                            if (st == null) {
                                Text(text = strings.BEST_CONN_SEARCHING, color = Design.accent, fontSize = (12 * s).sp)
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size((66 * s).dp)) {
                                        RadarSweep(color = Design.accent, modifier = Modifier.fillMaxSize().graphicsLayer { }, progress = st.progress)
                                    }
                                    Spacer(modifier = Modifier.width((12 * s).dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.BEST_CONN_TESTING
                                                .replace("{n}", st.tested.toString())
                                                .replace("{total}", st.total.toString()),
                                            color = Design.white,
                                            fontSize = (12 * s).sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                        Spacer(modifier = Modifier.height((6 * s).dp))
                                        MeterBar(fraction = st.progress, color = Design.accent, height = (4 * s).dp)
                                        Spacer(modifier = Modifier.height((6 * s).dp))
                                        Text(
                                            text = "${(st.progress * 100f).toInt()}% · 60 s",
                                            color = ScoutSecondary,
                                            fontSize = (10 * s).sp,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                val ranked = st.candidates.filter { it.ok }.sortedByDescending { it.score }.take(3)
                                Spacer(modifier = Modifier.height((10 * s).dp))
                                if (st.current != null) {
                                    CandidateRow(candidate = st.current!!, s = s, highlight = true, strings = strings)
                                }
                                ranked.forEach { c ->
                                    Spacer(modifier = Modifier.height((6 * s).dp))
                                    CandidateRow(candidate = c, s = s, highlight = false, strings = strings)
                                }
                                // Live ranking of everything measured so far: bars glide as each probe lands,
                                // so the user watches the field sort itself instead of reading a list.
                                val bars = (st.candidates.filter { it.ok } + listOfNotNull(st.current))
                                    .distinctBy { it.endpoint }
                                    .sortedByDescending { it.score }
                                    .take(4)
                                if (bars.size >= 2) {
                                    Spacer(modifier = Modifier.height((8 * s).dp))
                                    RankedBars(
                                        entries = bars.map { it.label to it.score },
                                        activeLabel = st.current?.label,
                                        color = Design.accent,
                                        activeColor = ScoutGreen,
                                        barHeight = (4 * s).dp,
                                        labelWidth = (74 * s).dp,
                                    )
                                }
                            }
                        }
                        ScoutPhase.SWITCHING -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size((16 * s).dp),
                                    color = Design.accent,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width((10 * s).dp))
                                Text(
                                    text = strings.BEST_CONN_SWITCHING,
                                    color = Design.white,
                                    fontSize = (12 * s).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            state?.best?.let { target ->
                                Spacer(modifier = Modifier.height((10 * s).dp))
                                CandidateRow(candidate = target, s = s, highlight = true, strings = strings)
                            }
                        }
                        ScoutPhase.LOCKED, ScoutPhase.KEEPING -> {
                            val st = state
                            val active = st?.activeLink ?: st?.best ?: st?.current
                            if (active != null) {
                                ActiveLinkRow(candidate = active, s = s, strings = strings)
                                Spacer(modifier = Modifier.height((8 * s).dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // The countdown lives in its own leaf: the once-a-second tick re-composes this text only.
                                    NextCheckLeaf(fallbackSeconds = st?.nextCheckInSeconds ?: 0, s = s, strings = strings)
                                    if ((st?.switches ?: 0) > 0) {
                                        Spacer(modifier = Modifier.width((8 * s).dp))
                                        MiniTag(icon = Icons.Default.SwapHoriz, text = strings.BEST_CONN_SWITCHED, color = ScoutAmber, s = s, popKey = st?.switches ?: 0)
                                    }
                                }
                                // The agent's own line: its live round trip (green dot) and, in words, why it last
                                // searched — the card says what happened, not only that something did.
                                val liveRtt = st?.liveRttMs ?: -1
                                Spacer(modifier = Modifier.height((5 * s).dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size((6 * s).dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(if (weak) ScoutAmber else if (liveRtt >= 0) ScoutGreen else ScoutSecondary),
                                    )
                                    Spacer(modifier = Modifier.width((6 * s).dp))
                                    Text(
                                        text = "${strings.AGENT_LIVE_RTT} ${if (liveRtt >= 0) "$liveRtt ms" else "\u2014"}",
                                        color = if (weak) ScoutAmber else ScoutSecondary,
                                        fontSize = (10 * s).sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    st?.agentReason?.let { code ->
                                        agentReasonText(code, strings)?.let { text ->
                                            Spacer(modifier = Modifier.width((6 * s).dp))
                                            Text(text = "\u00b7 $text", color = ScoutSecondary.copy(alpha = 0.85f), fontSize = (10 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                // What the agent remembers (across sessions) and how hard it is looking now.
                                val memEdges = st?.memoryEdges ?: 0
                                if (memEdges > 0) {
                                    Spacer(modifier = Modifier.height((5 * s).dp))
                                    Text(
                                        text = strings.AGENT_MEMORY.replace("%1\$d", memEdges.toString()).replace("%2\$d", (st?.memoryProven ?: 0).toString()) +
                                            if ((st?.agentLevel ?: 0) >= 2) " \u00b7 ${strings.AGENT_LEVEL_WIDE}" else "",
                                        color = ScoutSecondary.copy(alpha = 0.85f),
                                        fontSize = (10 * s).sp,
                                        maxLines = 1,
                                    )
                                }
                                // The agent's layered chart: the live round trip over the throughput, against the
                                // RTT the link was locked on at. Only once there is something to show.
                                val hist = st?.history ?: emptyList()
                                if (hist.size >= 2) {
                                    Spacer(modifier = Modifier.height((6 * s).dp))
                                    LayeredLinkChart(
                                        samples = hist,
                                        baselineRttMs = active.latencyMs,
                                        accent = ScoutGreen,
                                        modifier = Modifier.fillMaxWidth(),
                                        height = (72 * s).dp,
                                    )
                                }
                                val activeRouteKey = active.routeUiKey()
                                val others = (st?.candidates ?: emptyList())
                                    .filter { it.ok && it.routeUiKey() != activeRouteKey }
                                    .distinctBy { it.routeUiKey() }
                                    .sortedByDescending { it.score }
                                    .take(3)
                                others.forEach { c ->
                                    Spacer(modifier = Modifier.height((6 * s).dp))
                                    CandidateRow(candidate = c, s = s, highlight = false, strings = strings)
                                }
                                // Link quality as a gauge, next to the field it was picked from: the ring eases to
                                // the active link's score and breathes while the tunnel is up; the bars rank it
                                // against the measured alternatives in one glance.
                                Spacer(modifier = Modifier.height((8 * s).dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size((46 * s).dp)) {
                                        RingGauge(
                                            fraction = active.score,
                                            color = ScoutGreen,
                                            live = true,
                                            stroke = (4 * s).dp,
                                            modifier = Modifier.fillMaxSize(),
                                        ) {
                                            Text(
                                                text = if (active.score > 0f) "${(active.score * 100f).toInt()}" else "\u2014",
                                                color = Design.white,
                                                fontSize = (12 * s).sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width((12 * s).dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.BEST_CONN_QUALITY,
                                            color = ScoutSecondary,
                                            fontSize = (9.5 * s).sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                        Spacer(modifier = Modifier.height((5 * s).dp))
                                        val bars = (listOfNotNull(active) + others)
                                            .distinctBy { it.routeUiKey() }
                                            .sortedByDescending { it.score }
                                            .take(4)
                                        RankedBars(
                                            entries = bars.map { it.label to it.score },
                                            activeLabel = active.label,
                                            color = Design.accent,
                                            activeColor = ScoutGreen,
                                            barHeight = (4 * s).dp,
                                            labelWidth = (74 * s).dp,
                                        )
                                    }
                                }
                                if (st != null && st.best == null && st.candidates.isNotEmpty() && others.isEmpty()) {
                                    Spacer(modifier = Modifier.height((8 * s).dp))
                                    Text(
                                        text = strings.BEST_CONN_NONE,
                                        color = ScoutSecondary,
                                        fontSize = (10.5 * s).sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            } else if (st != null && st.candidates.isNotEmpty()) {
                                Text(text = strings.BEST_CONN_NONE, color = ScoutSecondary, fontSize = (11 * s).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            } else {
                                Text(text = strings.BEST_CONN_IDLE, color = ScoutSecondary, fontSize = (11 * s).sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ScoutCandidate.routeUiKey(): String =
    "${protocol.lowercase()}|${transport.lowercase()}|${path.lowercase()}|${endpoint.lowercase()}"

private fun ScoutCandidate.routePathLabel(strings: AppStrings): String =
    if (path.equals("upstream", ignoreCase = true)) strings.UPSTREAM_PROXY else strings.ROUTING_FILTER_DIRECT

/** One measured route: name, configured path, edge address, latency and a score meter with the throughput. */
@Composable
private fun CandidateRow(candidate: ScoutCandidate, s: Float, highlight: Boolean, strings: AppStrings) {
    val color = when {
        !candidate.ok -> ScoutSecondary
        candidate.isCurrent -> ScoutGreen
        else -> Design.accent
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape((10 * s).dp))
            .background(if (highlight) color.copy(alpha = 0.12f) else Design.inset.copy(alpha = 0.55f))
            // A fresh measurement of this row (a re-check that re-measured it) lights the row up once.
            .flashOnChange(key = "${candidate.routeUiKey()}|${candidate.score}", color = color, strength = 0.28f)
            .padding(horizontal = (10 * s).dp, vertical = (7 * s).dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${candidate.label} · ${candidate.routePathLabel(strings)}",
                color = Design.white,
                fontSize = (11.5 * s).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width((6 * s).dp))
            Text(
                text = candidate.endpoint,
                color = ScoutSecondary,
                fontSize = (10 * s).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width((8 * s).dp))
            Text(
                text = if (candidate.latencyMs >= 0) "${candidate.latencyMs} ms" else "—",
                color = color,
                fontSize = (10.5 * s).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height((5 * s).dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MeterBar(
                fraction = if (candidate.ok) candidate.score else 0f,
                color = color,
                modifier = Modifier.weight(1f),
                height = (3.5f * s).dp,
            )
            Spacer(modifier = Modifier.width((8 * s).dp))
            Text(
                text = "${strings.BEST_CONN_SPEED} ${formatScoutKbps(candidate.kbps)}",
                color = ScoutSecondary,
                fontSize = (10 * s).sp,
                maxLines = 1,
            )
        }
    }
}

/** The link the tunnel runs on: lit edge, latency + throughput spelled out. */
@Composable
private fun ActiveLinkRow(candidate: ScoutCandidate, s: Float, strings: AppStrings) {
    val color = Design.accent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape((12 * s).dp))
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0.08f))))
            // The seamless hand-off: the new link's panel lights up once as it takes over.
            .flashOnChange(key = candidate.routeUiKey(), color = ScoutGreen, strength = 0.32f)
            .gradientBorder(
                colors = listOf(color.copy(alpha = 0.55f), Color.White.copy(alpha = 0.04f)),
                cornerRadius = (12 * s).dp,
            )
            .padding(horizontal = (12 * s).dp, vertical = (10 * s).dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = ScoutGreen, modifier = Modifier.size((16 * s).dp))
            Spacer(modifier = Modifier.width((8 * s).dp))
            Text(
                text = "${candidate.label} · ${candidate.routePathLabel(strings)}",
                color = Design.white,
                fontSize = (13 * s).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width((6 * s).dp))
            Text(
                text = candidate.endpoint,
                color = Design.white.copy(alpha = 0.72f),
                fontSize = (11 * s).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width((8 * s).dp))
            MiniTag(
                icon = null,
                text = if (candidate.isCurrent) strings.BEST_CONN_CURRENT else strings.BEST_CONN_BEST,
                color = if (candidate.isCurrent) ScoutGreen else color,
                s = s,
            )
        }
        Spacer(modifier = Modifier.height((6 * s).dp))
        Text(
            text = "${strings.BEST_CONN_LATENCY} ${if (candidate.latencyMs >= 0) "${candidate.latencyMs} ms" else "—"}   ·   ${strings.BEST_CONN_SPEED} ${formatScoutKbps(candidate.kbps)}",
            color = Design.white.copy(alpha = 0.78f),
            fontSize = (10.5 * s).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Small pill tag; with [popKey] it pops once whenever that key changes (the switch counter going up). */
@Composable
private fun MiniTag(icon: ImageVector?, text: String, color: Color, s: Float, popKey: Any? = null) {
    Row(
        modifier = Modifier
            .popOnChange(popKey)
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = (7 * s).dp, vertical = (3 * s).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size((11 * s).dp))
            Spacer(modifier = Modifier.width((3 * s).dp))
        }
        Text(text = text, color = color, fontSize = (9.5 * s).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The radar badge with the re-check countdown drawn as a ring around it: the ring fills as the interval
 * elapses (green while the link is healthy, amber while it has faded) and starts over at each check.
 * Reads the per-second countdown flow itself — the tick re-composes this badge only.
 */
@Composable
private fun ScoutBadge(lit: Boolean, tracking: Boolean, weak: Boolean, intervalSec: Int, fallbackSeconds: Int, s: Float) {
    val live = Bridge.scoutCountdown.collectAsState().value
    val seconds = if (live > 0) live else fallbackSeconds
    val fraction = if (tracking && intervalSec > 0) (1f - seconds.toFloat() / intervalSec.toFloat()).coerceIn(0f, 1f) else 0f
    Box(modifier = Modifier.size((38 * s).dp), contentAlignment = Alignment.Center) {
        IosIconBadge(
            icon = Icons.Default.Radar,
            backgroundColor = if (lit) Design.accent else Design.accentDeep,
            scaleFactor = s,
        )
        CountdownRing(
            fraction = fraction,
            color = if (weak) ScoutAmber else ScoutGreen,
            modifier = Modifier.matchParentSize(),
            stroke = (1.8f * s).dp,
        )
    }
}

/** "Next check 2:41" — its own leaf so the once-a-second tick never re-composes the card around it. */
@Composable
private fun NextCheckLeaf(fallbackSeconds: Int, s: Float, strings: AppStrings) {
    val live = Bridge.scoutCountdown.collectAsState().value
    val seconds = if (live > 0) live else fallbackSeconds
    Text(
        text = "${strings.BEST_CONN_NEXT_CHECK} ${formatClock(seconds)}",
        color = ScoutSecondary,
        fontSize = (10.5 * s).sp,
        maxLines = 1,
    )
}

/** Compact segmented selector for in-card options (no outer padding, small type). */
@Composable
fun CompactSegmented(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape((10).dp))
            .background(Design.inset)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) Design.accentDeep else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(index) }
                    .padding(horizontal = (10).dp, vertical = (5).dp)
                    .testTag("scout_interval_$index"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) Design.white else ScoutSecondary.copy(alpha = if (enabled) 1f else 0.4f),
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The link event (Bridge.linkNotice) in words while it is current; null when there is nothing to say. */
fun linkNoticeText(n: LinkNotice, strings: AppStrings): String? {
    if (!n.isCurrent()) return null
    return when (n.kind) {
        LinkNoticeKind.SEARCHING -> strings.LINK_NOTICE_SEARCHING
        LinkNoticeKind.REPLACED -> strings.LINK_NOTICE_REPLACED + (n.detail.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        LinkNoticeKind.BRIDGED -> strings.LINK_NOTICE_BRIDGED
        LinkNoticeKind.NONE_FOUND -> strings.LINK_NOTICE_NONE_FOUND
        LinkNoticeKind.PSIPHON_RETRYING -> strings.LINK_NOTICE_PSIPHON_RETRYING
        LinkNoticeKind.EXIT_LOCAL -> strings.LINK_NOTICE_EXIT_LOCAL
        LinkNoticeKind.NONE -> null
    }
}

/** The agent's reason code (ScoutState.agentReason) in words; null when there is nothing to say. */
fun agentReasonText(code: String, strings: AppStrings): String? = when (code) {
    "silent" -> strings.AGENT_WHY_SILENT
    "slow" -> strings.AGENT_WHY_SLOW
    "throughput" -> strings.AGENT_WHY_THROUGHPUT
    "heartbeat" -> strings.AGENT_WHY_HEARTBEAT
    "scheduled" -> strings.AGENT_WHY_SCHEDULED
    "chain" -> strings.AGENT_WHY_CHAIN
    "trend" -> strings.AGENT_WHY_TREND
    "switch_failed" -> strings.AGENT_WHY_SWITCH_FAILED
    else -> null
}

/** kbit/s → "3.1 Mb/s" or "640 kb/s" without platform-specific number formatting. */
fun formatScoutKbps(kbps: Int): String = when {
    kbps < 0 -> "—"
    kbps >= 1000 -> {
        val tenths = (kbps / 100) // 3124 kbit/s -> 31 -> 3.1
        "${tenths / 10}.${tenths % 10} Mb/s"
    }
    else -> "$kbps kb/s"
}

/** 305 → "5:05" */
fun formatClock(totalSeconds: Int): String {
    val t = totalSeconds.coerceAtLeast(0)
    return "${t / 60}:${(t % 60).toString().padStart(2, '0')}"
}
