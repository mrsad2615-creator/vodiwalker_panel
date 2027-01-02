package io.github.immaghzbad.aetherst.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.immaghzbad.aetherst.shared.data.IpInfo
import io.github.immaghzbad.aetherst.shared.data.PingState
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.SessionTraffic
import io.github.immaghzbad.aetherst.shared.ui.components.AmbientBackground
import io.github.immaghzbad.aetherst.shared.ui.components.LocalSessionSnapshot
import io.github.immaghzbad.aetherst.shared.ui.components.SessionSnapshot
import io.github.immaghzbad.aetherst.shared.ui.screens.DashboardScreen
import io.github.immaghzbad.aetherst.shared.ui.theme.Design
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Offscreen renders of the dashboard in each connection state.
 *
 * Run with `./gradlew :app:testDebugUnitTest --tests "*Screenshots*"`;
 * PNGs land in app/build/outputs/roborazzi/ and are uploaded by CI so the UI
 * can be reviewed without an emulator.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DashboardScreenshots {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val noopUriHandler = object : UriHandler {
        override fun openUri(uri: String) = Unit
    }

    private fun render(
        status: ConnectionStatus,
        elapsed: Long = 0L,
        traffic: SessionTraffic = SessionTraffic(),
        ip: IpInfo = IpInfo(),
        ping: PingState = PingState(),
    ) {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides noopUriHandler) {
                MaterialTheme(colorScheme = darkColorScheme(), typography = Typography()) {
                    // Same backdrop MainScreen paints behind the pager.
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF05060A))) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(listOf(Design.baseTop, Design.baseBottom)))
                        )
                        AmbientBackground(
                            tone = when (status) {
                                ConnectionStatus.RUNNING, ConnectionStatus.TUN_ACTIVE -> Design.green
                                ConnectionStatus.ERROR, ConnectionStatus.FAILED -> Design.red
                                ConnectionStatus.STOPPED -> Design.accent
                                else -> Design.amber
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        CompositionLocalProvider(LocalSessionSnapshot provides SessionSnapshot(elapsed, traffic)) {
                        DashboardScreen(
                            config = AetherConfig(),
                            connectionStatus = status,
                            ipInfo = ip,
                            pingState = ping,
                            appVersion = "1.7.1",
                            onToggleVpn = {},
                            onUpdateProtocol = {},
                            bottomContentPadding = 90.dp,
                        )
                        }
                    }
                }
            }
        }
        composeTestRule.mainClock.advanceTimeBy(1_200L)
        composeTestRule.waitForIdle()
    }

    /**
     * Roborazzi resolves relative paths against the test JVM's working directory,
     * which is not stable across Gradle setups — so write to an explicit,
     * absolute folder that CI knows to pick up: app/build/roborazzi-screens/.
     */
    private fun capture(name: String) {
        val dir = File("build/roborazzi-screens").apply { mkdirs() }
        composeTestRule.onRoot().captureRoboImage(File(dir, "$name.png"))
    }

    @Test
    fun dashboard_idle() {
        render(ConnectionStatus.STOPPED)
        capture("dashboard_idle")
    }

    @Test
    fun dashboard_connecting() {
        render(ConnectionStatus.STARTING)
        capture("dashboard_connecting")
    }

    @Test
    fun dashboard_connected() {
        io.github.immaghzbad.aetherst.shared.platform.Bridge.connectDurationMs.value = 820L
        io.github.immaghzbad.aetherst.shared.platform.Bridge.connectInstant.value = true
        render(
            status = ConnectionStatus.RUNNING,
            elapsed = 2 * 3600L + 14 * 60L + 9L,
            traffic = SessionTraffic(
                uploadedBytes = 1_284_921_856L,
                downloadedBytes = 7_916_418_432L,
                uploadSpeedBps = 184_000.0,
                downloadSpeedBps = 2_411_000.0,
            ),
            ip = IpInfo(ip = "104.28.212.9", country = "Germany", countryCode = "DE"),
            ping = PingState(tcpConnectMs = 38L),
        )
        capture("dashboard_connected")
    }

    @Test
    fun dashboard_error() {
        render(ConnectionStatus.ERROR)
        capture("dashboard_error")
    }
}
