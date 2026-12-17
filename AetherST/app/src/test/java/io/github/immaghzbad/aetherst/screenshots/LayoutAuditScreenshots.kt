package io.github.immaghzbad.aetherst.screenshots

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.fetchSemanticsNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.immaghzbad.aetherst.shared.data.IpInfo
import io.github.immaghzbad.aetherst.shared.data.PingState
import io.github.immaghzbad.aetherst.shared.i18n.LocalAppStrings
import io.github.immaghzbad.aetherst.shared.i18n.StringsFa
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import io.github.immaghzbad.aetherst.shared.model.AetherScanMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind
import io.github.immaghzbad.aetherst.shared.model.FastestResult
import io.github.immaghzbad.aetherst.shared.model.OnboardingState
import io.github.immaghzbad.aetherst.shared.model.OnboardingStep
import io.github.immaghzbad.aetherst.shared.model.ProtocolAttemptResult
import io.github.immaghzbad.aetherst.shared.model.ProtocolTestStatus
import io.github.immaghzbad.aetherst.shared.model.SessionTraffic
import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import io.github.immaghzbad.aetherst.shared.model.ScoutPhase
import io.github.immaghzbad.aetherst.shared.model.ScoutState
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import io.github.immaghzbad.aetherst.shared.ui.components.AmbientBackground
import io.github.immaghzbad.aetherst.shared.ui.components.IosSegmentedOptions
import io.github.immaghzbad.aetherst.shared.ui.components.LayerChip
import io.github.immaghzbad.aetherst.shared.ui.components.LocalSessionSnapshot
import io.github.immaghzbad.aetherst.shared.ui.components.SessionSnapshot
import io.github.immaghzbad.aetherst.shared.ui.screens.DashboardScreen
import io.github.immaghzbad.aetherst.shared.ui.screens.OnboardingScreen
import io.github.immaghzbad.aetherst.shared.ui.screens.SettingsPage
import io.github.immaghzbad.aetherst.shared.ui.screens.SettingsScreen
import io.github.immaghzbad.aetherst.shared.ui.screens.RoutingRulesScreen
import io.github.immaghzbad.aetherst.shared.model.RoutingRule
import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.ui.theme.Design
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Numeric layout audit.
 *
 * Renders the screens a user actually sees on a small phone (360×760 dp) in
 * Persian/RTL and English/LTR, at normal and large font scale, and records —
 * as plain text — every text node's bounds, any overlapping or clipped text and
 * a coarse luminance thumbnail of the render. The point is to catch "words run
 * into each other" / clipped labels / wrong (light) backgrounds without having
 * to transfer screenshots: `build/roborazzi-screens/audit.txt` is all text.
 *
 * Run with `./gradlew :app:testDebugUnitTest --tests "*Screenshots*"`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h760dp-xxhdpi")
class LayoutAuditScreenshots {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val noopUriHandler = object : UriHandler {
        override fun openUri(uri: String) = Unit
    }

    private val section = StringBuilder()
    private val dir = File("build/roborazzi-screens").apply { mkdirs() }
    private val auditFile get() = File(dir, "audit.txt")

    private data class TextBox(
        val text: String,
        val l: Float, val t: Float, val r: Float, val b: Float,
        val clippedW: Boolean, val clippedH: Boolean,
    )

    // ------------------------------------------------------------------ frame

    private fun frame(
        name: String,
        rtl: Boolean,
        fa: Boolean,
        fontScale: Float,
        content: @Composable () -> Unit,
    ) {
        val density = composeTestRule.density
        section.appendLine("=== $name  (rtl=$rtl fa=$fa fontScale=$fontScale, 360x760dp)")
        try {
            composeTestRule.mainClock.autoAdvance = false
            composeTestRule.setContent {
                val strings = if (fa) StringsFa else LocalAppStrings.current
                CompositionLocalProvider(
                    LocalUriHandler provides noopUriHandler,
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalAppStrings provides strings,
                    LocalDensity provides Density(density.density, fontScale = fontScale),
                ) {
                    MaterialTheme(colorScheme = darkColorScheme(), typography = Typography()) {
                        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF05060A))) {
                            // Same backdrop MainScreen paints behind everything.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Brush.verticalGradient(listOf(Design.baseTop, Design.baseBottom)))
                            )
                            AmbientBackground(tone = Design.accent, modifier = Modifier.fillMaxSize())
                            content()
                        }
                    }
                }
            }
            composeTestRule.mainClock.advanceTimeBy(1_500L)
            composeTestRule.waitForIdle()
            composeTestRule.onRoot().captureRoboImage(File(dir, "$name.png"))
            preview(name)

            val boxes = collectTextBoxes(density)
            val overlaps = findOverlaps(boxes)
            val clipped = boxes.count { it.clippedW || it.clippedH }
            section.appendLine(thumbnail(name))
            section.appendLine("-- text nodes: ${boxes.size}, overlapping pairs: ${overlaps.size}, clipped nodes: $clipped")
            overlaps.take(40).forEach { (a, b) ->
                section.appendLine("   OVERLAP: \"${a.text}\" [${fmt(a)}]  <->  \"${b.text}\" [${fmt(b)}]")
            }
            boxes.sortedBy { it.t }.take(140).forEach {
                val flag = if (it.clippedW || it.clippedH) " CLIPPED" else ""
                section.appendLine("   [${fmt(it)}]$flag \"${it.text}\"")
            }
        } catch (e: Throwable) {
            section.appendLine("RENDER FAILED: ${e::class.java.simpleName}: ${e.message?.take(400)}")
        } finally {
            section.appendLine()
        }
    }

    // ------------------------------------------------------------- semantics

    private fun collectTextBoxes(density: Density): List<TextBox> {
        val matcher = SemanticsMatcher("hasText") { it.config.contains(SemanticsProperties.Text) }
        val nodes = composeTestRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
        val d = density.density
        return nodes.mapNotNull { n ->
            val texts = n.config.getOrNull(SemanticsProperties.Text) ?: return@mapNotNull null
            val label = texts.joinToString(" | ") { it.text }.replace('\n', ' ').trim()
            if (label.isEmpty()) return@mapNotNull null
            val b = n.boundsInRoot
            TextBox(
                text = label,
                l = b.left / d, t = b.top / d, r = b.right / d, b = b.bottom / d,
                clippedW = b.width < n.size.width - 2f,
                clippedH = b.height < n.size.height - 2f,
            )
        }
    }

    private fun findOverlaps(boxes: List<TextBox>): List<Pair<TextBox, TextBox>> {
        val out = mutableListOf<Pair<TextBox, TextBox>>()
        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val a = boxes[i]
                val b = boxes[j]
                val ox = minOf(a.r, b.r) - maxOf(a.l, b.l)
                val oy = minOf(a.b, b.b) - maxOf(a.t, b.t)
                if (ox > 2f && oy > 2f) out += a to b
            }
        }
        return out
    }

    private fun fmt(b: TextBox): String =
        "%.0f,%.0f..%.0f,%.0f".format(b.l, b.t, b.r, b.b)

    // ------------------------------------------------------------- thumbnail

    /** 40×80 luminance map (' '=black … '@'=white) so the composition is readable as text. */
    private fun thumbnail(name: String, cols: Int = 40, rows: Int = 80): String {
        val bmp = BitmapFactory.decodeFile(File(dir, "$name.png").absolutePath)
            ?: return "(thumbnail unavailable)"
        val scaled = Bitmap.createScaledBitmap(bmp, cols, rows, true)
        val ramp = " .:-=+*#%@"
        val sb = StringBuilder()
        var topLum = 0f
        var topN = 0
        var allLum = 0f
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val c = scaled.getPixel(x, y)
                val lum = (0.299f * AndroidColor.red(c) + 0.587f * AndroidColor.green(c) + 0.114f * AndroidColor.blue(c)) / 255f
                if (y < rows / 8) { topLum += lum; topN++ }
                allLum += lum
                sb.append(ramp[(lum * (ramp.length - 1)).toInt().coerceIn(0, ramp.length - 1)])
            }
            sb.append('\n')
        }
        sb.insert(0, "-- luminance: top band %.2f, whole frame %.2f (0=black, 1=white)\n".format(topLum / maxOf(topN, 1), allLum / (cols * rows)))
        return sb.toString()
    }

    // ---------------------------------------------------------------- screens

    private fun config(fa: Boolean) = if (fa) AetherConfig(appLanguage = "fa") else AetherConfig(appLanguage = "en")

    @Composable
    private fun Dashboard(fa: Boolean, status: ConnectionStatus, elapsed: Long = 0L, traffic: SessionTraffic = SessionTraffic(), ip: IpInfo = IpInfo(), ping: PingState = PingState(), cfg: AetherConfig? = null) {
        CompositionLocalProvider(LocalSessionSnapshot provides SessionSnapshot(elapsed, traffic)) {
            DashboardScreen(
                config = cfg ?: config(fa),
                connectionStatus = status,
                ipInfo = ip,
                pingState = ping,
                appVersion = "1.17.2",
                onToggleVpn = {},
                onUpdateProtocol = {},
                bottomContentPadding = 90.dp,
            )
        }
    }

    @Composable
    private fun Settings(page: SettingsPage?) {
        SettingsScreen(
            config = config(fa = true),
            isBatteryOptimized = false,
            onUpdateConfig = {},
            onUpdateTunnelEngine = {},
            onApplyPreset = {},
            onOpenSplitTunneling = {},
            onOpenRoutingRules = {},
            onRequestBatteryOptimization = {},
            onResetAll = {},
            onExportBackup = {},
            onImportBackup = {},
            onOptimizeMtu = {},
            initialPage = page,
            bottomContentPadding = 90.dp,
        )
    }

    @Composable
    private fun Routing(iranBypass: Boolean, rules: List<RoutingRule>) {
        RoutingRulesScreen(
            rules = rules,
            importConflictRules = null,
            importErrorMessage = null,
            onAddRule = { _, _ -> },
            onRemoveRule = { _ -> },
            onUpdateMode = { _, _ -> },
            onClearAllRules = {},
            onCleanPattern = { it },
            onValidatePattern = { true },
            onExportRules = {},
            onImportRules = {},
            onImportInternalRules = {},
            onResolveConflict = { _, _ -> },
            onCancelImport = {},
            onClearImportError = {},
            onShowToast = { _, _ -> },
            onBack = {},
            scaleFactor = 1f,
            iranBypass = iranBypass,
            iranBypassApps = true,
            iranCustomDomains = setOf("shop-example.ir", "my-company.com"),
            iranCustomApps = setOf("com.example.bank"),
            iranStats = Triple(57546, 2455, 165),
        )
    }

    @Composable
    private fun Onboarding(state: OnboardingState) {
        OnboardingScreen(
            state = state,
            onGetStarted = {},
            onRetryRegistration = {},
            onCancelRegistration = {},
            onUpdateScanMode = {},
            onRequestVpnPermission = {},
            onRequestNotificationPermission = {},
            onRequestBatteryOptimization = {},
            onFinish = {},
            appLanguage = "fa",
            onSelectLanguage = {},
            onConfirmLanguage = {},
        )
    }

    /** JPEG copy of a render (720 px wide) that can be shared as a design preview. */
    private fun preview(name: String) {
        val src = BitmapFactory.decodeFile(File(dir, "$name.png").absolutePath) ?: return
        val w = 720
        val h = src.height * w / src.width
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        File(dir, "preview_$name.jpg").outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 86, it) }
    }

    // ------------------------------------------------------------------ tests

    @Test
    fun audit_segmented_fa() = frame("audit_segmented_fa", rtl = true, fa = true, fontScale = 1f) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            IosSegmentedOptions(options = listOf("بکش", "لمسی"), selectedIndex = 1, onSelect = {})
            IosSegmentedOptions(options = listOf("خودکار", "English", "فارسی"), selectedIndex = 2, onSelect = {})
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LayerChip(label = "ECH", active = false, enabled = true, onClick = {}, modifier = Modifier.weight(1f))
                LayerChip(label = "کلوک (ضد DPI)", active = true, enabled = true, onClick = {}, modifier = Modifier.weight(1f))
            }
        }
    }

    @Test
    fun audit_dashboard_fa_idle() = frame("audit_dashboard_fa_idle", rtl = true, fa = true, fontScale = 1f) {
        Dashboard(fa = true, status = ConnectionStatus.STOPPED)
    }

    /** Turbo connect switched on, disconnected: the pill above the connect button is lit. */
    @Test
    fun audit_dashboard_fa_turbo() = frame("audit_dashboard_fa_turbo", rtl = true, fa = true, fontScale = 1f) {
        Dashboard(fa = true, status = ConnectionStatus.STOPPED, cfg = config(fa = true).copy(turboConnect = true))
    }

    /** A turbo connect in flight: no pre-connect search, the core is raised on the remembered compatible route (the two flagship
     *  modes are exclusive now, so this frame is turbo alone — the strong-connection card is not shown). */
    @Test
    fun audit_dashboard_fa_turbo_connecting() = frame("audit_dashboard_fa_turbo_connecting", rtl = true, fa = true, fontScale = 1f) {
        Dashboard(fa = true, status = ConnectionStatus.STARTING, cfg = config(fa = true).copy(turboConnect = true))
    }

    @Test
    fun audit_dashboard_fa_connected() = frame("audit_dashboard_fa_connected", rtl = true, fa = true, fontScale = 1f) {
        Dashboard(
            fa = true,
            status = ConnectionStatus.RUNNING,
            elapsed = 2 * 3600L + 14 * 60L + 9L,
            traffic = SessionTraffic(
                uploadedBytes = 1_284_921_856L,
                downloadedBytes = 7_916_418_432L,
                uploadSpeedBps = 184_000.0,
                downloadSpeedBps = 2_411_000.0,
            ),
            ip = IpInfo(ip = "104.28.212.9", country = "آلمان", countryCode = "DE"),
            ping = PingState(ms = 38L),
        )
    }

    @Test
    fun audit_dashboard_fa_bridged_notice_keeps_route_badge_readable() {
        val previousNotice = Bridge.linkNotice.value
        val previousTun = Bridge.tunActive.value
        val previousDualLayer = Bridge.dualLayerActive.value
        val previousPsiphon = Bridge.psiphonConnected.value
        val previousScout = Bridge.scoutState.value
        val previousConnectDuration = Bridge.connectDurationMs.value
        val previousConnectInstant = Bridge.connectInstant.value
        Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.BRIDGED, at = System.currentTimeMillis())
        Bridge.tunActive.value = true
        Bridge.dualLayerActive.value = true
        Bridge.psiphonConnected.value = true
        Bridge.scoutState.value = null
        Bridge.connectDurationMs.value = null
        Bridge.connectInstant.value = false
        try {
            frame("audit_dashboard_fa_bridged_notice", rtl = true, fa = true, fontScale = 1f) {
                Dashboard(
                    fa = true,
                    status = ConnectionStatus.RUNNING,
                    elapsed = 4 * 60L + 8L,
                    ip = IpInfo(ip = "172.233.255.24"),
                    ping = PingState(error = "timeout"),
                    cfg = config(fa = true).copy(
                        protocol = AetherProtocol.WG,
                        dualLayer = true,
                        psiphonEnabled = true,
                    ),
                )
            }
            composeTestRule.onNodeWithTag("status_link_notice").assertExists()
            composeTestRule.onNodeWithText(StringsFa.DASHBOARD_PING_TIMEOUT).assertExists()
            val cardHeightDp = composeTestRule.onNodeWithTag("status_hero_card")
                .fetchSemanticsNode().boundsInRoot.height / composeTestRule.density.density
            val protocolWidthDp = composeTestRule.onNodeWithTag("status_protocol_badge")
                .fetchSemanticsNode().boundsInRoot.width / composeTestRule.density.density
            assertTrue("Status card should wrap its content, not fill the phone height: ${cardHeightDp}dp", cardHeightDp < 520f)
            assertTrue("Protocol badge should remain horizontal and readable: ${protocolWidthDp}dp", protocolWidthDp >= 50f)
        } finally {
            Bridge.linkNotice.value = previousNotice
            Bridge.tunActive.value = previousTun
            Bridge.dualLayerActive.value = previousDualLayer
            Bridge.psiphonConnected.value = previousPsiphon
            Bridge.scoutState.value = previousScout
            Bridge.connectDurationMs.value = previousConnectDuration
            Bridge.connectInstant.value = previousConnectInstant
        }
    }

    /**
     * Flagship measurement line: exit country + ping + speed through the Psiphon chain, and the same link
     * without it (v7.4) — the longer row must still fit at the big font scale. One frame per test: the
     * compose rule's activity takes content only once.
     */
    @Test
    fun audit_dashboard_fa_fastest_bigfont() {
        Bridge.fastestResult.value = FastestResult(source = "psiphon", countryCode = "NL", ip = "203.0.113.42", pingMs = 180, kbps = 4100, directPingMs = 140, directKbps = 2600)
        try {
            frame("audit_dashboard_fa_fastest_bigfont", rtl = true, fa = true, fontScale = 1.3f) {
                Dashboard(
                    fa = true,
                    status = ConnectionStatus.RUNNING,
                    elapsed = 14 * 60L + 9L,
                    ip = IpInfo(ip = "203.0.113.42", country = "هلند", countryCode = "NL"),
                    ping = PingState(ms = 180L),
                    cfg = config(fa = true).copy(dualLayer = true, psiphonEnabled = true),
                )
            }
        } finally {
            Bridge.fastestResult.value = null
        }
    }

    @Test
    fun audit_dashboard_fa_fastest() {
        Bridge.fastestResult.value = FastestResult(source = "psiphon", countryCode = "NL", ip = "203.0.113.42", pingMs = 180, kbps = 4100, directPingMs = 140, directKbps = 2600)
        try {
            frame("audit_dashboard_fa_fastest", rtl = true, fa = true, fontScale = 1f) {
                Dashboard(
                    fa = true,
                    status = ConnectionStatus.RUNNING,
                    elapsed = 14 * 60L + 9L,
                    ip = IpInfo(ip = "203.0.113.42", country = "هلند", countryCode = "NL"),
                    ping = PingState(ms = 180L),
                    cfg = config(fa = true).copy(dualLayer = true, psiphonEnabled = true),
                )
            }
        } finally {
            Bridge.fastestResult.value = null
        }
    }

    @Test
    fun audit_dashboard_fa_chain_active() {
        Bridge.dualLayerActive.value = true
        Bridge.lastResortActive.value = false
        Bridge.connectDurationMs.value = 9_400L
        Bridge.connectInstant.value = false
        try {
            // Flagship on, WireGuard selected, Psiphon chain switched on by the user: exit through Psiphon.
            frame("audit_dashboard_fa_chain_active", rtl = true, fa = true, fontScale = 1f) {
                Dashboard(
                    fa = true,
                    status = ConnectionStatus.RUNNING,
                    elapsed = 14 * 60L + 9L,
                    traffic = SessionTraffic(
                        uploadedBytes = 212_411_856L,
                        downloadedBytes = 1_916_418_432L,
                        uploadSpeedBps = 96_000.0,
                        downloadSpeedBps = 1_140_000.0,
                    ),
                    ip = IpInfo(ip = "203.0.113.42", country = "هلند", countryCode = "NL"),
                    ping = PingState(ms = 212L),
                    cfg = config(fa = true).copy(dualLayer = true, psiphonEnabled = true),
                )
            }
        } finally {
            Bridge.dualLayerActive.value = false
            Bridge.lastResortActive.value = false
            Bridge.connectDurationMs.value = null
            Bridge.connectInstant.value = false
        }
    }

    @Test
    fun audit_dashboard_fa_chain_connecting() {
        // WireGuard is up, the Psiphon chain the user switched on is being raised over it.
        frame("audit_dashboard_fa_chain_connecting", rtl = true, fa = true, fontScale = 1f) {
            Dashboard(fa = true, status = ConnectionStatus.VALIDATING, cfg = config(fa = true).copy(dualLayer = true, psiphonEnabled = true, bestConnectionEnabled = false))
        }
    }

    @Test
    fun audit_dashboard_fa_idle_bigfont() = frame("audit_dashboard_fa_idle_bigfont", rtl = true, fa = true, fontScale = 1.3f) {
        Dashboard(fa = true, status = ConnectionStatus.STOPPED)
    }

    @Test
    fun audit_dashboard_en_idle() = frame("audit_dashboard_en_idle", rtl = false, fa = false, fontScale = 1f) {
        Dashboard(fa = false, status = ConnectionStatus.STOPPED)
    }

    @Test
    fun audit_dashboard_fa_scout_searching() {
        Bridge.scoutState.value = ScoutState(
            phase = ScoutPhase.SEARCHING,
            progress = 0.42f,
            tested = 5,
            total = 12,
            candidates = listOf(
                ScoutCandidate(label = "WireGuard", endpoint = "162.159.192.1:2408", protocol = "wg", transport = "udp", latencyMs = 96, kbps = 1420, score = 0.29f, ok = true),
                ScoutCandidate(label = "MASQUE H2", endpoint = "188.114.96.1:443", protocol = "masque", transport = "h2", latencyMs = 74, kbps = 3120, score = 0.47f, ok = true),
                ScoutCandidate(label = "WireGuard", endpoint = "188.114.97.1:2408", protocol = "wg", transport = "udp", latencyMs = -1, kbps = -1, score = 0f, ok = false),
            ),
            current = null,
        )
        Bridge.connectDurationMs.value = null
        Bridge.connectInstant.value = false
        try {
            frame("audit_dashboard_fa_scout_searching", rtl = true, fa = true, fontScale = 1f) {
                Dashboard(fa = true, status = ConnectionStatus.STARTING, cfg = config(fa = true).copy(bestConnectionEnabled = true, protocol = AetherProtocol.WG))
            }
        } finally {
            Bridge.scoutState.value = null
            Bridge.connectDurationMs.value = null
            Bridge.connectInstant.value = false
        }
    }

    /** The scout card after a search has locked on: one active edge, two measured alternatives. */
    private fun lockedScoutState(): ScoutState {
        val best = ScoutCandidate(label = "MASQUE H2", endpoint = "188.114.96.1:443", protocol = "masque", transport = "h2", latencyMs = 68, kbps = 4860, score = 0.73f, ok = true, isCurrent = true)
        return ScoutState(
            phase = ScoutPhase.KEEPING,
            progress = 1f,
            tested = 12,
            total = 12,
            candidates = listOf(
                best,
                ScoutCandidate(label = "WireGuard", endpoint = "162.159.192.1:2408", protocol = "wg", transport = "udp", latencyMs = 96, kbps = 1420, score = 0.29f, ok = true),
                ScoutCandidate(label = "MASQUE H3", endpoint = "162.159.193.1:443", protocol = "masque", transport = "h3", latencyMs = 81, kbps = 2210, score = 0.38f, ok = true),
            ),
            current = ScoutCandidate(label = "WireGuard", endpoint = "\u2014", protocol = "wg", transport = "udp", latencyMs = 210, kbps = 1840, score = 0.33f, ok = true, isCurrent = true),
            best = best,
            activeLink = best,
            nextCheckInSeconds = 4 * 60 + 52,
            switches = 1,
            lastDurationMs = 31_400L,
        )
    }

    private fun withLockedScout(block: () -> Unit) {
        Bridge.scoutState.value = lockedScoutState()
        Bridge.connectDurationMs.value = 820L
        Bridge.connectInstant.value = true
        try {
            block()
        } finally {
            Bridge.scoutState.value = null
            Bridge.connectDurationMs.value = null
            Bridge.connectInstant.value = false
        }
    }

    @Test
    fun audit_dashboard_fa_scout_locked() = withLockedScout {
        frame("audit_dashboard_fa_scout_locked", rtl = true, fa = true, fontScale = 1f) {
            Dashboard(fa = true, status = ConnectionStatus.RUNNING, cfg = config(fa = true).copy(bestConnectionEnabled = true, protocol = AetherProtocol.WG))
        }
    }

    /** Same state on a tall viewport, so the best-connection card (quality gauge, ranked bars) is in frame. */
    @Test
@Config(sdk = [35], qualifiers = "w360dp-h1300dp-xxhdpi")
    fun audit_dashboard_fa_scout_locked_card() = withLockedScout {
        frame("audit_dashboard_fa_scout_locked_card", rtl = true, fa = true, fontScale = 1f) {
            Dashboard(fa = true, status = ConnectionStatus.RUNNING, cfg = config(fa = true).copy(bestConnectionEnabled = true, protocol = AetherProtocol.WG))
        }
    }

    @Test
    fun audit_settings_fa_main() = frame("audit_settings_fa_main", rtl = true, fa = true, fontScale = 1f) {
        Settings(page = null)
    }

    @Test
    fun audit_settings_fa_interface() = frame("audit_settings_fa_interface", rtl = true, fa = true, fontScale = 1f) {
        Settings(page = SettingsPage.INTERFACE)
    }

    @Test
    fun audit_settings_fa_connection() = frame("audit_settings_fa_connection", rtl = true, fa = true, fontScale = 1f) {
        Settings(page = SettingsPage.CONNECTION)
    }

    @Test
    fun audit_routing_fa_iran_bypass() = frame("audit_routing_fa_iran_bypass", rtl = true, fa = true, fontScale = 1f) {
        Routing(
            iranBypass = true,
            rules = listOf(
                RoutingRule("domain:streaming-example.com", RoutingMode.TUNNEL),
                RoutingRule("domain:ads-example.com", RoutingMode.BLOCK),
            ),
        )
    }

    @Test
    fun audit_routing_fa_iran_bypass_off() = frame("audit_routing_fa_iran_bypass_off", rtl = true, fa = true, fontScale = 1f) {
        Routing(iranBypass = false, rules = emptyList())
    }

    @Test
    fun audit_onboarding_fa_welcome() = frame("audit_onboarding_fa_welcome", rtl = true, fa = true, fontScale = 1f) {
        Onboarding(OnboardingState(currentStep = OnboardingStep.WELCOME, selectedScanMode = AetherScanMode.TURBO))
    }

    @Test
    fun audit_onboarding_fa_protocol_test() = frame("audit_onboarding_fa_protocol_test", rtl = true, fa = true, fontScale = 1f) {
        Onboarding(
            OnboardingState(
                currentStep = OnboardingStep.PROTOCOL_TEST,
                isProcessing = true,
                activeProtocol = AetherProtocol.WG,
                selectedScanMode = AetherScanMode.TURBO,
                protocolResults = listOf(
                    ProtocolAttemptResult(AetherProtocol.MASQUE, ProtocolTestStatus.FAILED, "Handshake incomplete"),
                    ProtocolAttemptResult(AetherProtocol.WG, ProtocolTestStatus.REGISTERING),
                ),
            )
        )
    }

    @After
    fun appendSection() {
        auditFile.appendText(section.toString())
    }

    companion object {
        @JvmStatic
@BeforeClass
        fun resetAuditFile() {
            File("build/roborazzi-screens/audit.txt").delete()
        }
    }
}
