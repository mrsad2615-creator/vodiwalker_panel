package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.ChainProvider
import io.github.immaghzbad.aetherst.shared.model.ConnectionMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStartPolicyTest {
    @Test
    fun stoppedStatusSkipsTeardownOnlyWhenNoControllerAttemptOwnsResources() {
        assertTrue(ConnectionStartPolicy.maySkipStopTeardown(ConnectionStatus.STOPPED, hasOwnedAttempt = false))
        assertFalse(ConnectionStartPolicy.maySkipStopTeardown(ConnectionStatus.STOPPED, hasOwnedAttempt = true))
        assertFalse(ConnectionStartPolicy.maySkipStopTeardown(ConnectionStatus.STARTING, hasOwnedAttempt = false))
    }

    @Test
    fun sameConfigPendingWarmStartIsNotCancelledBeforeItsPortCheckCompletes() {
        assertTrue(ConnectionStartPolicy.keepPreWarm(sameConfig = true, coreAlive = false, startPending = true))
    }

    @Test
    fun changedConfigDoesNotReuseAnOldPendingWarmStart() {
        assertFalse(ConnectionStartPolicy.keepPreWarm(sameConfig = false, coreAlive = false, startPending = true))
    }

    @Test
    fun tunnelMayUseAnAdoptedCoreWhenTheConfiguredPortMuxCouldNotBind() {
        assertTrue(ConnectionStartPolicy.canAdoptMeasuredCoreWithoutMux(ConnectionMode.TUNNEL))
        assertFalse(ConnectionStartPolicy.canAdoptMeasuredCoreWithoutMux(ConnectionMode.PROXY_ONLY))
    }

    @Test
    fun onlyATunnelMayRetargetToAnAlternateFailClosedMuxPort() {
        assertTrue(ConnectionStartPolicy.canRetargetTunnelEngine(ConnectionMode.TUNNEL))
        assertFalse(ConnectionStartPolicy.canRetargetTunnelEngine(ConnectionMode.PROXY_ONLY))
        assertTrue(ConnectionStartPolicy.mayRebindSelectedPsiphonMux(true, ConnectionMode.TUNNEL))
        assertFalse(ConnectionStartPolicy.mayRebindSelectedPsiphonMux(false, ConnectionMode.TUNNEL))
        assertFalse(ConnectionStartPolicy.mayRebindSelectedPsiphonMux(true, ConnectionMode.PROXY_ONLY))
    }

    @Test
    fun requiredChainEngineMayTargetOnlyTheLocalMuxPort() {
        assertTrue(ConnectionStartPolicy.isSafeRequiredMuxTarget(28_765, 28_765, targetHostIsLocal = true))
        assertFalse(ConnectionStartPolicy.isSafeRequiredMuxTarget(28_765, 1_819, targetHostIsLocal = true))
        assertFalse(ConnectionStartPolicy.isSafeRequiredMuxTarget(28_765, 28_765, targetHostIsLocal = false))
        assertFalse(ConnectionStartPolicy.isSafeRequiredMuxTarget(0, 0, targetHostIsLocal = true))
    }

    @Test
    fun activeMuxAlwaysUsesTheLocalSocketEvenWhenTheConfiguredSocksHostIsRemote() {
        assertEquals("127.0.0.1", ConnectionStartPolicy.sessionSocksHost("198.18.0.1", muxActive = true))
        assertEquals("198.18.0.1", ConnectionStartPolicy.sessionSocksHost("198.18.0.1", muxActive = false))
        assertEquals("127.0.0.1", ConnectionStartPolicy.sessionSocksHost("", muxActive = false))
    }

    @Test
    fun directTunnelCanSwitchWithoutMuxButAnActiveChainNeedsAStableHttpMux() {
        assertTrue(ConnectionStartPolicy.canSwitchWithoutSocksMux(ConnectionMode.TUNNEL, chainActive = false, stableHttpMux = false))
        assertFalse(ConnectionStartPolicy.canSwitchWithoutSocksMux(ConnectionMode.TUNNEL, chainActive = true, stableHttpMux = false))
        assertTrue(ConnectionStartPolicy.canSwitchWithoutSocksMux(ConnectionMode.TUNNEL, chainActive = true, stableHttpMux = true))
        assertFalse(ConnectionStartPolicy.canSwitchWithoutSocksMux(ConnectionMode.PROXY_ONLY, chainActive = false, stableHttpMux = true))
    }

    @Test
    fun selectedPsiphonRetrySurvivesTransientReconnectButStopsWithTheSession() {
        assertTrue(ConnectionStartPolicy.shouldKeepSelectedChainRetry(ConnectionStatus.RECONNECTING))
        assertTrue(ConnectionStartPolicy.shouldKeepSelectedChainRetry(ConnectionStatus.VALIDATING))
        assertTrue(ConnectionStartPolicy.canAttemptSelectedChainRetry(ConnectionStatus.RUNNING))
        assertFalse(ConnectionStartPolicy.canAttemptSelectedChainRetry(ConnectionStatus.RECONNECTING))
        assertFalse(ConnectionStartPolicy.shouldKeepSelectedChainRetry(ConnectionStatus.STOPPED))
        assertFalse(ConnectionStartPolicy.shouldKeepSelectedChainRetry(ConnectionStatus.ERROR))
    }

    @Test
    fun selectedChainRetryNeedsAReadyDirectUnderlayCore() {
        assertTrue(ConnectionStartPolicy.isSelectedChainUnderlayReady(ConnectionStatus.DATAPLANE_VALIDATED))
        assertTrue(ConnectionStartPolicy.isSelectedChainUnderlayReady(ConnectionStatus.SOCKS_READY))
        assertTrue(ConnectionStartPolicy.isSelectedChainUnderlayReady(ConnectionStatus.RUNNING))
        assertFalse(ConnectionStartPolicy.isSelectedChainUnderlayReady(ConnectionStatus.STARTING))
        assertFalse(ConnectionStartPolicy.isSelectedChainUnderlayReady(ConnectionStatus.RECONNECTING))
        assertFalse(ConnectionStartPolicy.isSelectedChainUnderlayReady(ConnectionStatus.ERROR))
    }

    @Test
    fun socksReadyRetainsEvidenceThatTheDataPlaneWasValidated() {
        assertTrue(ConnectionStartPolicy.isDataPlaneValidated(ConnectionStatus.DATAPLANE_VALIDATED))
        assertTrue(ConnectionStartPolicy.isDataPlaneValidated(ConnectionStatus.SOCKS_READY))
        assertFalse(ConnectionStartPolicy.isDataPlaneValidated(ConnectionStatus.STARTING))
        assertFalse(ConnectionStartPolicy.isDataPlaneValidated(ConnectionStatus.VALIDATING))
        assertFalse(ConnectionStartPolicy.isDataPlaneValidated(ConnectionStatus.RECONNECTING))
        assertFalse(ConnectionStartPolicy.isDataPlaneValidated(ConnectionStatus.ERROR))
        assertEquals(300L, ConnectionStartPolicy.coreConnectSettleMs(ConnectionStatus.DATAPLANE_VALIDATED))
        assertEquals(300L, ConnectionStartPolicy.coreConnectSettleMs(ConnectionStatus.SOCKS_READY))
        assertEquals(1_500L, ConnectionStartPolicy.coreConnectSettleMs(ConnectionStatus.RECONNECTING))
    }

    @Test
    fun liveTunnelUsesTheAdoptedCorePortButStartupAndStoppedSessionsKeepTheConfiguredPort() {
        assertEquals(1_829, ConnectionStartPolicy.sessionSocksPort(1_819, 1_829, sessionLive = true))
        assertEquals(1_819, ConnectionStartPolicy.sessionSocksPort(1_819, 1_829, sessionLive = false))
        assertEquals(1_819, ConnectionStartPolicy.sessionSocksPort(1_819, 0, sessionLive = true))
    }

    @Test
    fun onlyAnEnabledLiveSessionTreatsDefaultNetworkLossAsAReconnect() {
        assertTrue(ConnectionStartPolicy.shouldMarkReconnectingOnNetworkLoss(
            ConnectionStatus.RUNNING,
            smartReconnect = true,
            userInitiatedStop = false,
        ))
        assertTrue(ConnectionStartPolicy.shouldMarkReconnectingOnNetworkLoss(
            ConnectionStatus.TUN_ACTIVE,
            smartReconnect = true,
            userInitiatedStop = false,
        ))
        assertFalse(ConnectionStartPolicy.shouldMarkReconnectingOnNetworkLoss(
            ConnectionStatus.RUNNING,
            smartReconnect = false,
            userInitiatedStop = false,
        ))
        assertFalse(ConnectionStartPolicy.shouldMarkReconnectingOnNetworkLoss(
            ConnectionStatus.RUNNING,
            smartReconnect = true,
            userInitiatedStop = true,
        ))
        assertFalse(ConnectionStartPolicy.shouldMarkReconnectingOnNetworkLoss(
            ConnectionStatus.STARTING,
            smartReconnect = true,
            userInitiatedStop = false,
        ))
        assertFalse(ConnectionStartPolicy.shouldMarkReconnectingOnNetworkLoss(
            ConnectionStatus.RECONNECTING,
            smartReconnect = true,
            userInitiatedStop = false,
        ))
    }

    @Test
    fun unavailableOrNormalRttDoesNotExtendTheInitialPsiphonStartDelay() {
        assertEquals(45, ConnectionStartPolicy.psiphonChainWaitSeconds(-1, 400, 45, 100))
        assertEquals(45, ConnectionStartPolicy.psiphonChainWaitSeconds(399, 400, 45, 100))
        assertEquals(100, ConnectionStartPolicy.psiphonChainWaitSeconds(400, 400, 45, 100))
    }

    @Test
    fun aPsiphonToggleIsNotSelectionWhenAnotherProviderOwnsTheChain() {
        assertTrue(ConnectionStartPolicy.isPsiphonExplicitlySelected(true, ChainProvider.PSIPHON))
        assertFalse(ConnectionStartPolicy.isPsiphonExplicitlySelected(false, ChainProvider.PSIPHON))
        assertFalse(ConnectionStartPolicy.isPsiphonExplicitlySelected(true, ChainProvider.TOR))
    }

    @Test
    fun explicitlySelectedPsiphonOnlyRemainsSupported() {
        val config = AetherConfig(
            psiphonEnabled = true,
            psiphonOnly = true,
            chainProvider = ChainProvider.PSIPHON,
        )
        assertTrue(PsiphonController.isSupported(config))
        assertFalse(config.isPsiphonChainSelected())
        assertTrue(config.copy(psiphonOnly = false).isPsiphonChainSelected())
        assertFalse(config.copy(psiphonEnabled = false, psiphonOnly = false).isPsiphonChainSelected())
        assertFalse(config.copy(chainProvider = ChainProvider.TOR, psiphonOnly = false).isPsiphonChainSelected())
        assertFalse(PsiphonController.isSupported(config.copy(chainProvider = ChainProvider.TOR)))
    }

    @Test
    fun startupLastResortCannotStartUnselectedPsiphon() {
        assertTrue(ConnectionStartPolicy.mayStartPsiphonLastResort(selectedPsiphonChain = true, lastResortFallbackEnabled = true))
        assertFalse(ConnectionStartPolicy.mayStartPsiphonLastResort(selectedPsiphonChain = false, lastResortFallbackEnabled = true))
        assertFalse(ConnectionStartPolicy.mayStartPsiphonLastResort(selectedPsiphonChain = true, lastResortFallbackEnabled = false))
    }

    @Test
    fun psiphonBridgeRequiresAnExplicitChainDualLayerAndEnabledLastResortFallback() {
        assertTrue(ConnectionStartPolicy.mayStartSelectedPsiphonBridge(true, true, true))
        assertFalse(ConnectionStartPolicy.mayStartSelectedPsiphonBridge(false, true, true))
        assertFalse(ConnectionStartPolicy.mayStartSelectedPsiphonBridge(true, false, true))
        assertFalse(ConnectionStartPolicy.mayStartSelectedPsiphonBridge(true, true, false))
    }
}
