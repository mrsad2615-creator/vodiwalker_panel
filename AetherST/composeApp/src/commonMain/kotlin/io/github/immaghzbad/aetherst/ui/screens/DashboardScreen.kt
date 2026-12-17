package io.github.immaghzbad.aetherst.shared.ui.screens
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.immaghzbad.aetherst.shared.ui.theme.AppPalette
import io.github.immaghzbad.aetherst.shared.ui.theme.Design
import io.github.immaghzbad.aetherst.shared.ui.components.*

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.platform.getSystemUtils
import io.github.immaghzbad.aetherst.platform.isDesktop
import io.github.immaghzbad.aetherst.platform.isWindows
import io.github.immaghzbad.aetherst.shared.data.IpInfo
import io.github.immaghzbad.aetherst.shared.data.PingState
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.data.PsiphonEgressRegistry
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol

import io.github.immaghzbad.aetherst.shared.model.AetherPerfProfile

import io.github.immaghzbad.aetherst.shared.model.AetherNoise
import io.github.immaghzbad.aetherst.shared.model.ChainProvider
import io.github.immaghzbad.aetherst.shared.model.TorMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionMode
import io.github.immaghzbad.aetherst.shared.model.PsiphonChainMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind
import io.github.immaghzbad.aetherst.shared.model.ScoutPhase
import io.github.immaghzbad.aetherst.shared.core.ConnectionController
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import io.github.immaghzbad.aetherst.shared.ui.components.LocalSessionSnapshot
import io.github.immaghzbad.aetherst.shared.ui.components.CountryFlag
import io.github.immaghzbad.aetherst.shared.i18n.LocalAppStrings
import io.github.immaghzbad.aetherst.shared.i18n.StringsFa
import io.github.immaghzbad.aetherst.shared.util.CountryNames
import kotlinx.coroutines.launch

private val IosCardBg = io.github.immaghzbad.aetherst.shared.ui.theme.Design.glassFill
private val IosGroupBg = AppPalette.divider
private val IosSecondaryLabel = AppPalette.textSecondary
private val IosActiveGreen = AppPalette.statusConnected
private val IosActiveBlue = AppPalette.accent
private val IosScanningAmber = AppPalette.statusScanning
private val IosErrorRed = AppPalette.statusError

@Composable
fun DashboardScreen(
    config: AetherConfig,
    connectionStatus: ConnectionStatus,
    ipInfo: IpInfo = IpInfo(),
    pingState: PingState = PingState(),
    appVersion: String = "1.0.0",
    onToggleVpn: () -> Unit,
    onForceStop: () -> Unit = {},
    onUpdateConfig: (AetherConfig) -> Unit = {},
    onUpdateProtocol: (AetherProtocol) -> Unit,
    onTogglePsiphon: (Boolean) -> Unit = {},
    onToggleTor: (Boolean) -> Unit = {},
    onRefreshIpInfo: () -> Unit = {},
    onRefreshPing: () -> Unit = {},
    onCopy: (String) -> Unit = {},
    onOpenSettingsToZeroTrust: () -> Unit = {},
    bottomContentPadding: Dp = 0.dp,
    platformContext: PlatformContext? = null,
    onSwipeDragging: (Boolean) -> Unit = {},
    /** A tap on a control that is locked while the tunnel is live explains itself here (never a dead control). */
    onShowToast: (String) -> Unit = {},
) {
    var showProxyOverlay by remember { mutableStateOf(true) }
    var showAdminRequiredDialog by remember { mutableStateOf(false) }
    var showSupportDialog by remember { mutableStateOf(false) }
    var supportDialogAuto by remember { mutableStateOf(true) }
    var showPsiphonSheet by remember { mutableStateOf(false) }
    var showTorSheet by remember { mutableStateOf(false) }
    val strings = LocalAppStrings.current
    val uriHandler = LocalUriHandler.current
    val settings = platformContext?.let { getSettings(it) }

    LaunchedEffect(Unit) {
        if (settings != null && !settings.getBoolean("support_dialog_dismissed", false)) {
            supportDialogAuto = true
            showSupportDialog = true
        }
    }
    val systemUtils = platformContext?.let { getSystemUtils(it) }

    LaunchedEffect(connectionStatus) {
        if (connectionStatus != ConnectionStatus.RUNNING) {
            showProxyOverlay = true
        }
    }

    // While the tunnel is live the protocol/mode/layer controls are locked (a change would rebuild the session);
    // their taps answer with a haptic and this line instead of doing nothing.
    val haptics = LocalHapticFeedback.current
    val lockedTap: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onShowToast(strings.LOCKED_WHILE_CONNECTED)
    }
    // Smart chain egress: say it once when the controller releases the Psiphon chain for this session.
    val chainReleasedAtTop = Bridge.chainAutoReleasedRatio.collectAsState().value
    LaunchedEffect(chainReleasedAtTop > 0f) {
        if (chainReleasedAtTop > 0f) onShowToast(strings.CHAIN_RELEASED_FOR_SPEED)
    }
    CompositionLocalProvider(LocalLockedFeedback provides lockedTap) {
    // The ambient background (gradient + aurora) is painted once by MainScreen behind the pager.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        val screenWidth = this.maxWidth
        val screenHeight = this.maxHeight
        val baseScale = screenWidth.value / 411f
        val scaleFactor = if (isDesktop) (baseScale * 0.82f).coerceIn(0.65f, 0.90f) else baseScale.coerceIn(0.7f, 1.1f)
        val isCompactHeight = screenHeight < 640.dp
        val isVeryCompactHeight = screenHeight < 580.dp
        val horizontalPadding = when {
            isDesktop -> 12.dp
            screenWidth < 360.dp -> 12.dp
            else -> 16.dp
        }

        // The whole screen scrolls: with best-connection on, its card and the protocol picker sit
        // below the fold on a 360x760dp phone and were unreachable. While the content fits, the
        // SpaceBetween keeps the connect button pinned to the bottom exactly as before.
        Column(
            modifier = Modifier
                // Desktop windows can be very wide; keep the control surface readable and centered.
                .widthIn(max = if (isDesktop) 880.dp else screenWidth)
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    bottom = bottomContentPadding + 10.dp
                ),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.padding(top = if (isDesktop) 8.dp else 36.dp),
                verticalArrangement = Arrangement.spacedBy(if (isDesktop) (10 * scaleFactor).dp else (14 * scaleFactor).dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        Text(
                            text = strings.APP_TITLE,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Design.white,
                            fontWeight = FontWeight.Bold,
                            fontSize = (26 * scaleFactor).sp,
                            lineHeight = (30 * scaleFactor).sp
                        )
                        Text(
                            text = if (config.connectionMode == ConnectionMode.TUNNEL) strings.SUBTITLE_TUNNEL else strings.SUBTITLE_PROXY,
                            style = MaterialTheme.typography.bodySmall,
                            color = IosSecondaryLabel,
                            fontSize = (12 * scaleFactor).sp,
                            lineHeight = (16 * scaleFactor).sp
                        )
                        if (config.protocol == AetherProtocol.ZERO_TRUST && connectionStatus == ConnectionStatus.RUNNING && config.teamName.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.VerifiedUser, null, tint = IosActiveGreen, modifier = Modifier.size((14 * scaleFactor).dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = buildString {
                                        append(config.teamName)
                                        val who = config.accessEmail.ifBlank { config.accessId.ifBlank { config.accessToken.takeIf { it.isNotBlank() }?.let { "token" } } }
                                        if (!who.isNullOrBlank()) append(" • $who")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IosActiveGreen,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = (12 * scaleFactor).sp
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (config.connectionMode == ConnectionMode.PROXY_ONLY && connectionStatus == ConnectionStatus.RUNNING) {
                            IconButton(
                                onClick = { showProxyOverlay = true },
                                modifier = Modifier.size((32 * scaleFactor).dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = strings.PROXY_INFO,
                                    tint = IosActiveBlue,
                                    modifier = Modifier.size((22 * scaleFactor).dp)
                                )
                            }
                            Spacer(modifier = Modifier.width((8 * scaleFactor).dp))
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Design.inset,
                            modifier = Modifier.clickable {
                                supportDialogAuto = false
                                showSupportDialog = true
                            }
                        ) {
                            Text(
                                text = "v$appVersion",
                                modifier = Modifier.padding(horizontal = (12 * scaleFactor).dp, vertical = (6 * scaleFactor).dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = IosActiveBlue,
                                fontSize = (10 * scaleFactor).sp
                            )
                        }
                    }
                }

                StaggeredAppear(index = 0, modifier = Modifier.fillMaxWidth()) {
                IosStatusHeroCard(
                    connectionStatus = connectionStatus,
                    config = config,
                    ipInfo = ipInfo,
                    pingState = pingState,
                    onRefreshIpInfo = onRefreshIpInfo,
                    onRefreshPing = onRefreshPing,
                    onCopy = onCopy,
                    hideConfigChips = isCompactHeight,
                    scaleFactor = scaleFactor
                )
                }

                if (isWindows && (connectionStatus == ConnectionStatus.RUNNING || connectionStatus == ConnectionStatus.TUN_ACTIVE)) {
                    WindowsProxyPortsCard(
                        config = config,
                        onCopy = onCopy,
                        scaleFactor = scaleFactor
                    )
                }

                if (!isVeryCompactHeight && (connectionStatus == ConnectionStatus.ERROR || connectionStatus == ConnectionStatus.RECONNECTING)) {
                    val isReconnecting = connectionStatus == ConnectionStatus.RECONNECTING
                    val bg = if (isReconnecting) IosScanningAmber.copy(alpha = 0.12f) else IosErrorRed.copy(alpha = 0.1f)
                    val tint = if (isReconnecting) IosScanningAmber else IosErrorRed
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = bg)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isReconnecting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = tint, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, null, tint = tint, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isReconnecting) {
                                    if (config.smartReconnect) "${strings.RECONNECTING_AUTO} (${config.reconnectRetryLimit} ${strings.LABEL_COUNTED} • ${config.reconnectSecs}s)" else strings.STATUS_RECONNECTING
                                } else {
                                    if (config.smartReconnect) strings.CONNECTION_FAILED_RETRY else strings.CONNECTION_FAILED_TRY
                                },
                                color = tint,
                                fontSize = (11 * scaleFactor).sp,
                                fontWeight = FontWeight.Medium
                            )
                            // Show *why* it failed: the most recent core/controller warning or error.
                            if (!isReconnecting) {
                                val reason = LogRepository.lastProblem.collectAsStateWithLifecycle().value?.message
                                if (!reason.isNullOrBlank()) {
                                    Text(
                                        text = reason.take(160),
                                        color = tint.copy(alpha = 0.85f),
                                        fontSize = (10 * scaleFactor).sp,
                                        lineHeight = (13 * scaleFactor).sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy((12 * scaleFactor).dp)
            ) {
                // The TUN's state for the button: a core without its interface is shown as reconnecting, never as connected.
                val tunUp = Bridge.tunActive.collectAsState().value
                if (!isDesktop) {
                    // One choice for the next connect: Normal, Turbo, and Strong are mutually exclusive.
                    StaggeredAppear(index = 2, modifier = Modifier.fillMaxWidth()) {
                        ConnectStrategySelector(
                            selectedStrategy = config.connectStrategy,
                            enabled = connectionStatus == ConnectionStatus.STOPPED ||
                                connectionStatus == ConnectionStatus.ERROR ||
                                connectionStatus == ConnectionStatus.FAILED,
                            onSelect = { strategy ->
                                if (strategy != config.connectStrategy) {
                                    onUpdateConfig(config.withConnectStrategy(strategy))
                                }
                            },
                            scaleFactor = scaleFactor,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val isWindows = remember { try { System.getProperty("os.name")?.lowercase()?.contains("win") == true } catch (_: Throwable) { false } }
                    val isAndroid = remember { !isDesktop }
                    val handleToggle: () -> Boolean = {
                        if (connectionStatus == ConnectionStatus.STOPPING) {
                            onForceStop()
                            true
                        } else if (config.protocol == AetherProtocol.ZERO_TRUST && connectionStatus == ConnectionStatus.STOPPED) {
                            if (config.zeroTrustError() != null) {
                                onOpenSettingsToZeroTrust()
                                false
                            } else {
                                onToggleVpn()
                                true
                            }
                        } else if (isWindows && config.connectionMode == ConnectionMode.TUNNEL && systemUtils?.isAdministrator() == false) {
                            showAdminRequiredDialog = true
                            false
                        } else {
                            onToggleVpn()
                            true
                        }
                    }
                    if (config.connectButtonStyle == "capsule") {
                        CapsuleConnectButton(
                            connectionStatus = connectionStatus,
                            onToggle = handleToggle,
                            onRecover = onForceStop,
                            modifier = Modifier.fillMaxWidth(),
                            scaleFactor = scaleFactor
                        )
                    } else if ((isDesktop && isWindows) || isAndroid) {
                        WindowsSwipeSwitch(
                            connectionStatus = connectionStatus,
                            onToggle = handleToggle,
                            onRecover = onForceStop,
                            onAdminCancelResetKey = if (showAdminRequiredDialog) 1 else 0,
                            modifier = Modifier.fillMaxWidth(),
                            scaleFactor = scaleFactor,
                            onDraggingChanged = onSwipeDragging,
                            isSwipeMode = config.connectButtonStyle != "capsule",
                            turbo = config.turboConnect && !config.torEnabled,
                            effectiveStatus = if (connectionStatus == ConnectionStatus.RUNNING && config.connectionMode == ConnectionMode.TUNNEL && !tunUp) ConnectionStatus.RECONNECTING else connectionStatus,
                        )
                    } else {
                        val minDim = if (screenWidth < screenHeight) screenWidth else screenHeight
                        val buttonSize = (minDim * 0.28f).coerceIn(90.dp, 140.dp)
                        IosPowerButton(
                            connectionStatus = connectionStatus,
                            onToggle = { handleToggle().let {} },
                            onRecover = onForceStop,
                            size = buttonSize
                        )
                    }
                }

                if (!isVeryCompactHeight) {
                    if (!isDesktop) {
                        StaggeredAppear(index = 3, modifier = Modifier.fillMaxWidth()) {
                        if (config.chainProvider == ChainProvider.TOR) {
                        val torAllowed = config.protocol != AetherProtocol.ZERO_TRUST
                        val torOn = config.torEnabled && torAllowed
                        val torCorner by animateDpAsState(targetValue = if (torOn) Design.radiusLg else 50.dp, animationSpec = tween(320, easing = FastOutSlowInEasing), label = "torCorner")
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = torCorner,
                            containerColor = Design.glassFillStrong,
                        ) {
                        // The capsule grows into a rounded card and back as the options row unfolds.
                        Column(modifier = Modifier.animateContentSize(animationSpec = Motion.ContentSpring)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Design.accentDeep), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Shield, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(strings.TOR_CHAIN, fontWeight = FontWeight.Bold, color = Color.White, fontSize = (13 * scaleFactor).sp)
                                        Text(if (!torAllowed) strings.TOR_NOT_AVAILABLE_ZT else strings.TOR_ROUTE_VIA, color = IosSecondaryLabel, fontSize = (10 * scaleFactor).sp)
                                    }
                                }
                                Switch(
                                    checked = config.torEnabled && torAllowed,
                                    onCheckedChange = { onToggleTor(it) },
                                    enabled = torAllowed && (connectionStatus == ConnectionStatus.STOPPED || connectionStatus == ConnectionStatus.ERROR),
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                                         checkedTrackColor = IosActiveGreen,
                                         checkedBorderColor = Color.Transparent,
                                         uncheckedThumbColor = Color.White,
                                         uncheckedTrackColor = AppPalette.inactiveTrack,
                                         uncheckedBorderColor = Color.Transparent,
                                         disabledCheckedTrackColor = IosActiveGreen.copy(alpha = 0.4f),
                                         disabledCheckedThumbColor = Color.White.copy(alpha = 0.9f),
                                         disabledCheckedBorderColor = Color.Transparent,
                                                                             disabledUncheckedTrackColor = AppPalette.inactiveTrack.copy(alpha = 0.6f),
                                         disabledUncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                                        disabledUncheckedBorderColor = Color.Transparent)
                                )
                            }
                                AnimatedVisibility(
                                    visible = torOn,
                                    enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(320)),
                                    exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
                                ) {
                                    Column {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f), thickness = 0.5.dp, modifier = Modifier.padding(start = 50.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { showTorSheet = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(AppPalette.accentVariant.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Settings, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(strings.SHOW_MORE_TOR, fontWeight = FontWeight.SemiBold, color = Color.White, fontSize = (12 * scaleFactor).sp)
                                            Text(strings.SHOW_MORE_SUBTITLE, color = IosSecondaryLabel, fontSize = (10 * scaleFactor).sp)
                                        }
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = IosSecondaryLabel, modifier = Modifier.size(16.dp))
                                    }
                                    }
                                }
                            }
                        }
                        } else {
                        val psiphonAllowed = config.protocol != AetherProtocol.ZERO_TRUST
                        val psiphonOn = config.psiphonEnabled && psiphonAllowed
                        val psiphonCorner by animateDpAsState(targetValue = if (psiphonOn) Design.radiusLg else 50.dp, animationSpec = tween(320, easing = FastOutSlowInEasing), label = "psiphonCorner")
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = psiphonCorner,
                            containerColor = Design.glassFillStrong,
                        ) {
                        Column(modifier = Modifier.animateContentSize(animationSpec = Motion.ContentSpring)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Design.accentDeep), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Shield, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(strings.PSIPHON_CHAIN, fontWeight = FontWeight.Bold, color = Color.White, fontSize = (13 * scaleFactor).sp)
                                        Text(
                                            if (!psiphonAllowed) strings.PSIPHON_NOT_AVAILABLE_ZT
                                            else if (config.psiphonEnabled) when (config.protocol) {
                                                AetherProtocol.MASQUE -> strings.PSIPHON_OVER_MASQUE
                                                AetherProtocol.WG -> strings.PSIPHON_OVER_WG
                                                AetherProtocol.GOOL -> strings.PSIPHON_OVER_GOOL
                                                AetherProtocol.ZERO_TRUST -> strings.PSIPHON_ROUTE_VIA
                                            } else strings.PSIPHON_ROUTE_VIA,
                                             color = IosSecondaryLabel,
                                            fontSize = (10 * scaleFactor).sp)
                                    }
                                }
                                Switch(
                                    checked = config.psiphonEnabled && psiphonAllowed,
                                    onCheckedChange = { onTogglePsiphon(it) },
                                    enabled = psiphonAllowed && (connectionStatus == ConnectionStatus.STOPPED || connectionStatus == ConnectionStatus.ERROR),
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                                         checkedTrackColor = IosActiveGreen,
                                         checkedBorderColor = Color.Transparent,
                                         uncheckedThumbColor = Color.White,
                                         uncheckedTrackColor = AppPalette.inactiveTrack,
                                         uncheckedBorderColor = Color.Transparent,
                                         disabledCheckedTrackColor = IosActiveGreen.copy(alpha = 0.4f),
                                         disabledCheckedThumbColor = Color.White.copy(alpha = 0.9f),
                                         disabledCheckedBorderColor = Color.Transparent,
                                                                             disabledUncheckedTrackColor = AppPalette.inactiveTrack.copy(alpha = 0.6f),
                                         disabledUncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                                        disabledUncheckedBorderColor = Color.Transparent)
                                )
                            }
                                AnimatedVisibility(
                                    visible = psiphonOn,
                                    enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(320)),
                                    exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
                                ) {
                                    Column {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f), thickness = 0.5.dp, modifier = Modifier.padding(start = 50.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { showPsiphonSheet = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(AppPalette.accentVariant.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Settings, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(strings.SHOW_MORE_PSIPHON, fontWeight = FontWeight.SemiBold, color = Color.White, fontSize = (12 * scaleFactor).sp)
                                            Text(strings.SHOW_MORE_SUBTITLE, color = IosSecondaryLabel, fontSize = (10 * scaleFactor).sp)
                                        }
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = IosSecondaryLabel, modifier = Modifier.size(16.dp))
                                    }
                                    }
                                }
                            }
                        }
                        }
                        }
                    }
                    if (isDesktop && isWindows) {
                        IosConnectionModeSegmentedControl(
                            selectedMode = config.connectionMode,
                            onModeSelected = { onUpdateConfig(config.copy(connectionMode = it)) },
                            enabled = connectionStatus == ConnectionStatus.STOPPED || connectionStatus == ConnectionStatus.ERROR,
                            scaleFactor = scaleFactor
                        )
                    }
                    val tunnelLive = connectionStatus != ConnectionStatus.STOPPED && connectionStatus != ConnectionStatus.ERROR && connectionStatus != ConnectionStatus.STOPPING
                    if (tunnelLive) {
                        ActiveLayersStrip(config = config, scaleFactor = scaleFactor)
                        Spacer(modifier = Modifier.height(10.dp))
                    } else if (config.protocol == AetherProtocol.MASQUE) {
                        ExtraLayerChips(
                            config = config,
                            enabled = connectionStatus == ConnectionStatus.STOPPED || connectionStatus == ConnectionStatus.ERROR,
                            onUpdateConfig = onUpdateConfig,
                            scaleFactor = scaleFactor,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    if (config.strongConnection && !isDesktop) {
                        StaggeredAppear(index = 1, modifier = Modifier.fillMaxWidth()) {
                            BestConnectionCard(
                                config = config,
                                onIntervalChange = { minutes -> onUpdateConfig(config.copy(bestConnectionIntervalMin = minutes)) },
                                scaleFactor = scaleFactor,
                                strategyEnabled = connectionStatus == ConnectionStatus.STOPPED ||
                                    connectionStatus == ConnectionStatus.ERROR ||
                                    connectionStatus == ConnectionStatus.FAILED,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    StaggeredAppear(index = 4, modifier = Modifier.fillMaxWidth()) {
                    IosProtocolSegmentedControl(
                        selectedProtocol = config.protocol,
                        onProtocolSelected = onUpdateProtocol,
                        enabled = connectionStatus == ConnectionStatus.STOPPED || connectionStatus == ConnectionStatus.ERROR,
                        allowedProtocols = if (config.isPsiphonActive() || config.isTorActive()) setOf(AetherProtocol.MASQUE, AetherProtocol.WG, AetherProtocol.GOOL) else null,
                        scaleFactor = scaleFactor
                    )
                    }
                }
            }
        }

        val offsetY = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()

        LaunchedEffect(showProxyOverlay) {
            if (showProxyOverlay) {
                offsetY.snapTo(0f)
            }
        }

        AnimatedVisibility(
            visible = (config.connectionMode == ConnectionMode.PROXY_ONLY || config.connectionMode == ConnectionMode.SYSTEM_PROXY) && connectionStatus == ConnectionStatus.RUNNING && showProxyOverlay && !isWindows,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 36.dp)
                .graphicsLayer { translationY = offsetY.value }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (offsetY.value < -100f) {
                                    showProxyOverlay = false
                                } else {
                                    offsetY.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                                }
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            scope.launch {
                                offsetY.snapTo((offsetY.value + dragAmount).coerceAtMost(20f))
                            }
                        }
                    )
                }
        ) {
            ProxyOverlayPill(
                host = config.socksHost,
                socksPort = config.socksPort,
                httpPort = config.httpPort,
                onHide = { showProxyOverlay = false },
                onCopy = onCopy,
                scaleFactor = scaleFactor,
                psiphonEnabled = config.psiphonEnabled,
                psiphonPort = Bridge.psiphonProxyPort.collectAsState().value?.toString() ?: config.psiphonSocksPort,
                torEnabled = config.torEnabled,
                torPort = config.torBindPort
            )
        }

        if (showAdminRequiredDialog) {
            AdminRequiredDialog(
                onRelaunch = {
                    showAdminRequiredDialog = false
                    systemUtils?.relaunchAsAdmin()
                },
                onDismiss = { showAdminRequiredDialog = false },
                scaleFactor = scaleFactor
            )
        }

        if (showSupportDialog) {
            SupportDialog(
                autoShow = supportDialogAuto,
                onJoin = {
                    settings?.putBoolean("support_dialog_dismissed", true)
                    showSupportDialog = false
                    uriHandler.openUri(TelegramChannelUrl)
                },
                onSkip = {
                    settings?.putBoolean("support_dialog_dismissed", true)
                    showSupportDialog = false
                },
                onCancel = { showSupportDialog = false },
                scaleFactor = scaleFactor
            )
        }
        if (showPsiphonSheet) {
            PsiphonOptionsSheet(
                config = config,
                onUpdateConfig = onUpdateConfig,
                onDismiss = { showPsiphonSheet = false },
                scaleFactor = scaleFactor
            )
        }
        if (showTorSheet) {
            TorOptionsSheet(
                config = config,
                onUpdateConfig = onUpdateConfig,
                onDismiss = { showTorSheet = false },
                scaleFactor = scaleFactor
            )
        }
    }
    }
}

private const val TelegramChannelUrl = "https://t.me/PowerSigma"

@Composable
private fun SupportDialog(
    autoShow: Boolean,
    onJoin: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit,
    scaleFactor: Float
) {
    Dialog(
        onDismissRequest = { if (autoShow) onSkip() else onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val strings = LocalAppStrings.current
        val isRtl = strings is StringsFa
        CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = IosCardBg),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
            ) {
                Column(
                    modifier = Modifier.padding((20 * scaleFactor).dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        strings.SUPPORT_AETHERST,
                        modifier = Modifier.fillMaxWidth(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (18 * scaleFactor).sp,
                        textAlign = TextAlign.Center,
                        style = androidx.compose.material3.LocalTextStyle.current.copy(
                            textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                        )
                    )
                    Spacer(modifier = Modifier.height((10 * scaleFactor).dp))
                    Text(
                        strings.SUPPORT_DIALOG_DESC,
                        modifier = Modifier.fillMaxWidth(),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = (13 * scaleFactor).sp,
                        lineHeight = (18 * scaleFactor).sp,
                        textAlign = TextAlign.Center,
                        style = androidx.compose.material3.LocalTextStyle.current.copy(
                            textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                        )
                    )
                    Spacer(modifier = Modifier.height((20 * scaleFactor).dp))
                    Button(
                        onClick = onJoin,
                        modifier = Modifier.fillMaxWidth().height((48 * scaleFactor).dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = IosActiveBlue, contentColor = Color.White)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            strings.JOIN_TELEGRAM,
                            fontWeight = FontWeight.Bold,
                            fontSize = (14 * scaleFactor).sp,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            style = androidx.compose.material3.LocalTextStyle.current.copy(
                                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                            )
                        )
                    }
                    Spacer(modifier = Modifier.height((8 * scaleFactor).dp))
                    TextButton(
                        onClick = { if (autoShow) onSkip() else onCancel() },
                        modifier = Modifier.fillMaxWidth().height((42 * scaleFactor).dp)
                    ) {
                        Text(
                            if (autoShow) strings.SKIP else strings.CANCEL,
                            color = IosSecondaryLabel,
                            fontWeight = FontWeight.Bold,
                            fontSize = (13 * scaleFactor).sp,
                            textAlign = TextAlign.Center,
                            style = androidx.compose.material3.LocalTextStyle.current.copy(
                                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                            )
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
fun AdminRequiredDialog(
    onRelaunch: () -> Unit,
    onDismiss: () -> Unit,
    scaleFactor: Float = 1f
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val strings = LocalAppStrings.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = (24 * scaleFactor).dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .widthIn(max = (340 * scaleFactor).dp)
                    .fillMaxWidth()
                    .clickable(enabled = false) { },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = AppPalette.surfaceRaised),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding((24 * scaleFactor).dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size((64 * scaleFactor).dp)
                            .clip(CircleShape)
                            .background(AppPalette.statusError.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = AppPalette.statusError,
                            modifier = Modifier.size((32 * scaleFactor).dp)
                        )
                    }

                    Spacer(modifier = Modifier.height((20 * scaleFactor).dp))

                    Text(
                        text = strings.ADMIN_REQUIRED,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = (20 * scaleFactor).sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height((12 * scaleFactor).dp))

                    Text(
                        text = strings.ADMIN_REQUIRED_DESC,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = (14 * scaleFactor).sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height((32 * scaleFactor).dp))

                    Column(
                        verticalArrangement = Arrangement.spacedBy((12 * scaleFactor).dp)
                    ) {
                        Button(
                            onClick = onRelaunch,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((52 * scaleFactor).dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppPalette.accent,
                                contentColor = Color.White
                            )
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.FlashOn, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.RELAUNCH_AS_ADMIN,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (15 * scaleFactor).sp
                                )
                            }
                        }

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((52 * scaleFactor).dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = strings.CANCEL,
                                color = Color.White.copy(alpha = 0.5f),
                                fontWeight = FontWeight.Medium,
                                fontSize = (15 * scaleFactor).sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProxyOverlayPill(
    host: String,
    socksPort: String,
    httpPort: String,
    onHide: () -> Unit,
    onCopy: (String) -> Unit,
    scaleFactor: Float,
    psiphonEnabled: Boolean = false,
    psiphonPort: String = "3080",
    torEnabled: Boolean = false,
    torPort: String = "3081"
) {
    val socksAddress = "$host:$socksPort"
    val httpAddress = "$host:$httpPort"
    val psiphonAddress = "$host:$psiphonPort"
    val torAddress = "$host:$torPort"

    Surface(
        modifier = Modifier
            .widthIn(max = 400.dp)
            .padding(horizontal = 8.dp)
            .shadow(24.dp, RoundedCornerShape(20.dp), spotColor = IosActiveBlue.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(20.dp),
        color = AppPalette.surfaceRaised.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(IosActiveBlue.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Dns, null, tint = IosActiveBlue, modifier = Modifier.size(20.dp))
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ProxyCopyRow(
                    label = "SOCKS5",
                    address = socksAddress,
                    onCopy = {
                        onCopy(socksAddress)
                    },
                    scaleFactor = scaleFactor
                )
                ProxyCopyRow(
                    label = "HTTP",
                    address = httpAddress,
                    onCopy = {
                        onCopy(httpAddress)
                    },
                    scaleFactor = scaleFactor
                )
                if (psiphonEnabled) {
                    ProxyCopyRow(
                        label = "Psiphon",
                        address = psiphonAddress,
                        onCopy = {
                            onCopy(psiphonAddress)
                        },
                        scaleFactor = scaleFactor
                    )
                }
                if (torEnabled) {
                    ProxyCopyRow(
                        label = "Tor",
                        address = torAddress,
                        onCopy = {
                            onCopy(torAddress)
                        },
                        scaleFactor = scaleFactor
                    )
                }
            }

            VerticalDivider(modifier = Modifier.height(36.dp), thickness = 1.dp, color = Color.White.copy(alpha = 0.1f))

            IconButton(
                onClick = onHide,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.Close, null, tint = IosSecondaryLabel, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ProxyCopyRow(
    label: String,
    address: String,
    onCopy: () -> Unit,
    scaleFactor: Float
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCopy() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Text(
                text = "$label:",
                style = MaterialTheme.typography.labelSmall,
                color = IosActiveBlue,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (9 * scaleFactor).sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = address,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = (12 * scaleFactor).sp,
                maxLines = 1
            )
        }
        Icon(
            imageVector = Icons.Default.ContentCopy,
            contentDescription = "Copy",
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size((14 * scaleFactor).dp)
        )
    }
}

@Composable
fun WindowsProxyPortsCard(
    config: AetherConfig,
    onCopy: (String) -> Unit,
    scaleFactor: Float
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = IosCardBg)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = (12 * scaleFactor).dp, vertical = (10 * scaleFactor).dp),
            verticalArrangement = Arrangement.spacedBy((6 * scaleFactor).dp)
        ) {
            Text(
                text = "PROXY PORTS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = IosSecondaryLabel,
                fontSize = (8.5 * scaleFactor).sp
            )
            ProxyCopyRow(
                label = "Counted",
                address = "127.0.0.1:10808 / 127.0.0.1:10809",
                onCopy = { onCopy("127.0.0.1:10808") },
                scaleFactor = scaleFactor
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.5.dp)
            ProxyCopyRow(
                label = "Core",
                address = "${config.socksHost}:${config.socksPort} / ${config.socksHost}:${config.httpPort}",
                onCopy = { onCopy("${config.socksHost}:${config.socksPort}") },
                scaleFactor = scaleFactor
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IosStatusHeroCard(
    connectionStatus: ConnectionStatus,
    config: AetherConfig,
    ipInfo: IpInfo = IpInfo(),
    pingState: PingState = PingState(),
    onRefreshIpInfo: () -> Unit = {},
    onRefreshPing: () -> Unit = {},
    onCopy: (String) -> Unit = {},
    hideConfigChips: Boolean = false,
    scaleFactor: Float = 1f
) {
    val strings = LocalAppStrings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val statusColor by animateColorAsState(
        targetValue = when (connectionStatus) {
            ConnectionStatus.RUNNING, ConnectionStatus.TUN_ACTIVE -> IosActiveGreen
            ConnectionStatus.STARTING, ConnectionStatus.VALIDATING, ConnectionStatus.DATAPLANE_VALIDATED, ConnectionStatus.SOCKS_READY, ConnectionStatus.RECONNECTING, ConnectionStatus.STOPPING -> IosScanningAmber
            ConnectionStatus.ERROR, ConnectionStatus.FAILED -> IosErrorRed
            ConnectionStatus.STOPPED -> IosSecondaryLabel
        },
        label = "statusColor"
    )
    // Best-connection mode: compare a bounded set of compatible routes before the core starts.
    val scoutSnapshot = Bridge.scoutState.collectAsState()
    val scoutPhase by remember { derivedStateOf { scoutSnapshot.value?.phase } }
    // Key of the protocol chip's one-shot pop: the active route. Derived, so probe progress alone never
    // re-composes this card; a protocol/transport/path change at the same endpoint still counts as a new route.
    val activeLinkKey by remember(config.protocol) {
        derivedStateOf {
            scoutSnapshot.value?.activeLink?.let { "${it.protocol}|${it.transport}|${it.path}|${it.endpoint}" }
                ?: config.protocol.name
        }
    }
    val scoutSearching = connectionStatus == ConnectionStatus.STARTING && scoutPhase == ScoutPhase.SEARCHING
    /** Two-layer connect progress: 1 = Psiphon road coming up, 2 = Cloudflare tunnel through it. */
    val dualPhase = Bridge.dualLayerPhase.collectAsState().value
    val lastResort = Bridge.lastResortActive.collectAsState().value && connectionStatus == ConnectionStatus.RUNNING
    val dualLayer = Bridge.dualLayerActive.collectAsState().value && connectionStatus == ConnectionStatus.RUNNING
    // Direct-underlay notices must not hide a separately confirmed, explicitly selected Psiphon egress path.
    val psiphonLayerActive = dualLayer && config.isPsiphonChainSelected() &&
        Bridge.psiphonConnected.collectAsState().value
    // The chain is up but the direct link carries the session (the chain was clearly slower): said as it is.
    val chainStandby = Bridge.chainStandby.collectAsState().value && connectionStatus == ConnectionStatus.RUNNING
    // Per-destination side road: Psiphon carries only the sites the core keeps refusing (everything else stays direct).
    val rescueRoad = Bridge.rescueChainActive.collectAsState().value && connectionStatus == ConnectionStatus.RUNNING
    // Turbo applies to every protocol (the chain too); only Tor and Zero Trust keep the plain path.
    val turboActive = config.turboConnect && !config.torEnabled && config.protocol != AetherProtocol.ZERO_TRUST
    // Smart chain egress: the controller set this when it released the Psiphon chain for the session.
    val chainReleasedRatio = Bridge.chainAutoReleasedRatio.collectAsState().value
    // The VPN service's word on the TUN: in TUNNEL mode this is what "connected" is conditioned on.
    val tunActive = Bridge.tunActive.collectAsState().value
    val chainReleased = chainReleasedRatio > 0f && connectionStatus == ConnectionStatus.RUNNING
    // Route events get their own full-width notice so a long explanation never squeezes the protocol badge.
    val linkNoticeState = Bridge.linkNotice.collectAsState().value
    val linkNotice = linkNoticeText(linkNoticeState, strings, psiphonLayerActive = psiphonLayerActive)
    val linkNoticeColor = if (linkNoticeState.kind == LinkNoticeKind.REPLACED) IosActiveGreen else IosScanningAmber
    val connectMs by Bridge.connectDurationMs.collectAsState()
    val connectInstant by Bridge.connectInstant.collectAsState()
    val statusText = when (connectionStatus) {
        // TUNNEL mode: the core alone is not a VPN — "connected" needs the interface up (Bridge.tunActive).
        ConnectionStatus.RUNNING, ConnectionStatus.TUN_ACTIVE -> when {
            config.connectionMode == ConnectionMode.TUNNEL && !tunActive -> strings.STATUS_RECONNECTING
            else -> (if (config.connectionMode == ConnectionMode.TUNNEL) strings.STATUS_PROTECTED_CONNECTED else strings.STATUS_PROXY_ACTIVE) + when { lastResort -> " · ${strings.FALLBACK_ACTIVE}"
                 dualLayer -> " · ${strings.DUAL_LAYER_ACTIVE}"
                 chainStandby -> " · ${strings.DUAL_LAYER_STANDBY}"
                 rescueRoad -> " · ${strings.RESCUE_ACTIVE}"
                else -> "" }
        }
        ConnectionStatus.STARTING -> when {
            dualPhase == 1 -> strings.DUAL_LAYER_PHASE_ROAD
            dualPhase == 2 -> strings.DUAL_LAYER_PHASE_CORE
            turboActive -> strings.STATUS_TURBO_CONNECTING
            scoutSearching -> strings.STATUS_SCOUT_SEARCHING
            else -> strings.STATUS_FINDING_SERVERS
        }
        ConnectionStatus.VALIDATING, ConnectionStatus.DATAPLANE_VALIDATED -> strings.STATUS_ESTABLISHING_LINK
        ConnectionStatus.SOCKS_READY -> strings.STATUS_CONNECTING
        ConnectionStatus.RECONNECTING -> strings.STATUS_RECONNECTING
        ConnectionStatus.STOPPING -> strings.STATUS_SWIPE_FORCE_STOP
        ConnectionStatus.ERROR, ConnectionStatus.FAILED -> strings.STATUS_CONNECTION_ERROR
        ConnectionStatus.STOPPED -> strings.STATUS_READY_TO_CONNECT
    }
    // A tap on the wrist when the tunnel comes up or drops: the one state change worth feeling.
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(connectionStatus) {
        if (connectionStatus == ConnectionStatus.RUNNING || connectionStatus == ConnectionStatus.ERROR || connectionStatus == ConnectionStatus.FAILED) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight(align = Alignment.Top)
            .testTag("status_hero_card"),
        cornerRadius = Design.radiusLg,
        glowColor = if (connectionStatus == ConnectionStatus.RUNNING) statusColor else null,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Design.radiusLg))
                .background(statusColor.copy(alpha = 0.07f))
        ) {
            Column(
                modifier = Modifier.wrapContentHeight(align = Alignment.Top).padding((14 * scaleFactor).dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy((8 * scaleFactor).dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Status dot with a halo that breathes outward while the tunnel is up, and a
                        // one-shot burst of rings and sparks the moment the tunnel comes up.
                        Box(modifier = Modifier.size((18 * scaleFactor).dp), contentAlignment = Alignment.Center) {
                            TurboBurst(color = statusColor, trigger = connectionStatus == ConnectionStatus.RUNNING, modifier = Modifier.fillMaxSize())
                            PulsingDot(
                                color = statusColor,
                                size = (7 * scaleFactor).dp,
                                glow = connectionStatus != ConnectionStatus.STOPPED,
                                ripple = connectionStatus == ConnectionStatus.RUNNING
                            )
                        }
                        Spacer(modifier = Modifier.width((4 * scaleFactor).dp))
                        // The status cross-fades, then ellipsizes instead of crowding the route badge.
                        AnimatedContent(
                            targetState = statusText,
                            modifier = Modifier.weight(1f),
                            transitionSpec = {
                                (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260)))
                                    .togetherWith(fadeOut(tween(160)))
                            },
                            label = "heroStatus",
                        ) { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.25.sp,
                                color = statusColor,
                                fontSize = (9 * scaleFactor).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.popOnChange(activeLinkKey).widthIn(max = 116.dp).testTag("status_protocol_badge"),
                        shape = RoundedCornerShape(Design.radiusSm),
                        color = Design.inset
                    ) {
                        val activeLink = scoutSnapshot.value?.activeLink
                        val protocolText = when {
                            activeLink != null -> activeLink.label
                            config.protocol == AetherProtocol.MASQUE -> if (config.h2Mode) "MASQUE (H2)" else "MASQUE (H3)"
                            else -> config.protocol.displayName
                        }
                        Text(
                            text = protocolText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = IosActiveBlue,
                            fontSize = (9 * scaleFactor).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                    }
                }

                if (linkNotice != null && (connectionStatus == ConnectionStatus.RUNNING || connectionStatus == ConnectionStatus.TUN_ACTIVE)) {
                    Spacer(modifier = Modifier.height((8 * scaleFactor).dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth().testTag("status_link_notice"),
                        shape = RoundedCornerShape(Design.radiusSm),
                        color = linkNoticeColor.copy(alpha = 0.12f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = linkNoticeColor,
                                modifier = Modifier.size((14 * scaleFactor).dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = linkNotice,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = linkNoticeColor,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = (10 * scaleFactor).sp,
                                lineHeight = (14 * scaleFactor).sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if ((connectionStatus == ConnectionStatus.RUNNING && connectMs != null) || chainReleased) {
                    Spacer(modifier = Modifier.height((6 * scaleFactor).dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (connectionStatus == ConnectionStatus.RUNNING && connectMs != null) {
                            Surface(shape = RoundedCornerShape(Design.radiusSm), color = IosActiveBlue.copy(alpha = 0.14f)) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = null,
                                        tint = if (turboActive) IosScanningAmber else IosActiveBlue,
                                        modifier = Modifier.size((10 * scaleFactor).dp),
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = if (connectInstant) strings.CONNECT_INSTANT else strings.CONNECTED_IN.replace("{s}", formatConnectSeconds(connectMs ?: 0L)),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = IosActiveBlue,
                                        fontSize = (8.5 * scaleFactor).sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        if (chainReleased) {
                            Surface(shape = RoundedCornerShape(Design.radiusSm), color = IosScanningAmber.copy(alpha = 0.14f)) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LinkOff,
                                        contentDescription = null,
                                        tint = IosScanningAmber,
                                        modifier = Modifier.size((10 * scaleFactor).dp),
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = strings.CHAIN_RELEASED_SHORT.replace("{x}", formatTenths(chainReleasedRatio)),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = IosScanningAmber,
                                        fontSize = (8.5 * scaleFactor).sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // "Data is moving": a soft light travels along a hairline under the status row while the tunnel
                // is up or coming up; a flat hairline while idle. Its own layer, nothing recomposes for it.
                Spacer(modifier = Modifier.height((8 * scaleFactor).dp))
                FlowLine(
                    active = connectionStatus != ConnectionStatus.STOPPED && connectionStatus != ConnectionStatus.ERROR && connectionStatus != ConnectionStatus.FAILED,
                    color = statusColor,
                    modifier = Modifier.fillMaxWidth().height((2 * scaleFactor).dp),
                )

                Spacer(modifier = Modifier.height((8 * scaleFactor).dp))

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ElapsedTimeLeaf(scaleFactor = scaleFactor)

                    if (connectionStatus == ConnectionStatus.RUNNING) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onRefreshPing() }
                                .shimmerLoading(active = pingState.isPinging)
                                .padding(2.dp)
                        ) {
                            Box(modifier = Modifier.spinOnce(pingState.ms)) {
                                if (pingState.isPinging) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size((11 * scaleFactor).dp),
                                        color = IosActiveBlue,
                                        strokeWidth = 1.5.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Speed,
                                        contentDescription = strings.DASHBOARD_PING,
                                        tint = if (pingState.error != null) IosErrorRed else IosActiveBlue,
                                        modifier = Modifier.size((15 * scaleFactor).dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = when {
                                    pingState.isPinging -> "..."
                                    pingState.error != null -> strings.DASHBOARD_PING_TIMEOUT
                                    pingState.ms >= 0 -> "${pingState.ms} ms"
                                    else -> strings.DASHBOARD_PING
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (pingState.error != null) IosErrorRed else IosActiveBlue,
                                fontSize = (11 * scaleFactor).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                            )
                        }
                    } else {
                        Text(
                            text = if (connectionStatus == ConnectionStatus.RECONNECTING) strings.DASHBOARD_RETRY else strings.DASHBOARD_NO_UPLINK,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (connectionStatus == ConnectionStatus.RECONNECTING) IosScanningAmber else IosSecondaryLabel,
                            modifier = Modifier.clickable { onRefreshPing() },
                            fontSize = (10 * scaleFactor).sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height((8 * scaleFactor).dp))

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                if (connectionStatus == ConnectionStatus.RUNNING) {
                    SessionTrafficLeaf(scaleFactor = scaleFactor)
                }

                Spacer(modifier = Modifier.height((8 * scaleFactor).dp))

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Design.radiusSm))
                        .combinedClickable(
                            onClick = { onRefreshIpInfo() },
                            onLongClick = {
                                if (ipInfo.ip.isNotEmpty()) {
                                    onCopy(ipInfo.ip)
                                }
                            }
                        ),
                    color = Design.inset
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (ipInfo.countryCode.isNotEmpty()) {
                                CountryFlag(
                                    countryCode = ipInfo.countryCode,
                                    size = (20 * scaleFactor).dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = IosActiveBlue,
                                    modifier = Modifier.size((20 * scaleFactor).dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(
                                    text = when {
                                        ipInfo.country.isNotEmpty() -> if (ipInfo.countryCode.isNotEmpty()) "${ipInfo.country} (${ipInfo.countryCode})" else ipInfo.country
                                        ipInfo.isLoading -> strings.DASHBOARD_IP_WAIT
                                        ipInfo.error != null -> strings.DASHBOARD_IP_ERROR
                                        else -> strings.DASHBOARD_IP_UNKNOWN
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        textDirection = if (ipInfo.country.isNotEmpty()) TextDirection.Ltr else if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = (11 * scaleFactor).sp
                                )
                            Text(
                                text = when {
                                    ipInfo.ip.isNotEmpty() -> ipInfo.ip
                                    ipInfo.isLoading -> strings.DASHBOARD_IP_LOCATING
                                    ipInfo.error != null -> strings.DASHBOARD_IP_NOT_FOUND
                                    else -> strings.DASHBOARD_IP_SHOW
                                },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDirection = if (ipInfo.ip.isNotEmpty()) TextDirection.Ltr else if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                ),
                                color = when {
                                    ipInfo.error != null -> IosErrorRed
                                    ipInfo.isLoading -> IosScanningAmber
                                    else -> IosSecondaryLabel
                                },
                                fontSize = (9 * scaleFactor).sp
                            )
                            }
                        }

                        // The refresh mark turns once each time a lookup lands (the key is the answer itself).
                        Box(modifier = Modifier.spinOnce(trigger = "${ipInfo.ip}|${ipInfo.countryCode}")) {
                            if (ipInfo.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size((12 * scaleFactor).dp),
                                    color = IosActiveBlue,
                                    strokeWidth = 1.5.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh",
                                    tint = IosSecondaryLabel,
                                    modifier = Modifier.size((12 * scaleFactor).dp)
                                )
                            }
                        }
                    }
                }
                }

                // Flagship/strong mode measurement: the exit country of the live link and what was measured through it.
                val fastest by Bridge.fastestResult.collectAsState()
                val fastestBusy by Bridge.fastestMeasuring.collectAsState()
                val measured = fastest
                // Same label as the IP card when the card already resolved this exit (name from the geo service), else
                // the built-in name table; always with the ISO code so the user can match it to the picker.
                val countryLabel = measured?.let { m ->
                    when {
                        m.countryCode.isEmpty() -> strings.FASTEST_COUNTRY_UNKNOWN
                        ipInfo.countryCode == m.countryCode && ipInfo.country.isNotEmpty() && ipInfo.country != "Unknown" -> "${ipInfo.country} (${m.countryCode})"
                        else -> "${CountryNames.display(m.countryCode)} (${m.countryCode})"
                    }
                }
                if (connectionStatus == ConnectionStatus.RUNNING && (measured != null || fastestBusy)) {
                    Spacer(modifier = Modifier.height((8 * scaleFactor).dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Design.radiusSm))
                            .background(IosActiveBlue.copy(alpha = 0.10f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            tint = IosActiveBlue,
                            modifier = Modifier.size((12 * scaleFactor).dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (measured != null) {
                                strings.FASTEST_RESULT
                                    .replace("{country}", countryLabel ?: strings.FASTEST_COUNTRY_UNKNOWN)
                                    .replace("{ping}", measured.pingMs.toString())
                                    .replace("{speed}", if (measured.kbps >= 0) formatSpeedValue(measured.kbps * 1000.0 / 8.0) else "—")
                                    .replace("{source}", if (measured.source == "psiphon") strings.FASTEST_SOURCE_PSIPHON else strings.FASTEST_SOURCE_EDGE) +
                                    // Through the Psiphon chain the direct link is measured too, so the user sees what the chain costs.
                                    (if (measured.directPingMs >= 0) strings.FASTEST_VS_DIRECT
                                        .replace("{ping}", measured.directPingMs.toString())
                                        .replace("{speed}", if (measured.directKbps >= 0) formatSpeedValue(measured.directKbps * 1000.0 / 8.0) else "—")
                                    else "")
                            } else strings.FASTEST_MEASURING,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = IosActiveBlue,
                            fontSize = (9 * scaleFactor).sp
                        )
                    }
                }

                if (!hideConfigChips) {
                    Spacer(modifier = Modifier.height((10 * scaleFactor).dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Design.radiusSm))
                            .background(Design.inset)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        IosConfigChip(label = "BYPASS", value = config.noise.displayName.split(" ")[0], scaleFactor = scaleFactor)
                        IosConfigChip(label = "SPEED", value = config.scanMode.name.take(6), scaleFactor = scaleFactor)
                        IosConfigChip(label = "NETWORK", value = config.ipMode.rawValue, scaleFactor = scaleFactor)
                    }
                }
            }
            // Light passing over the glass every 7 s while the tunnel is up (over the content, under the clip).
            AuroraBand(active = connectionStatus == ConnectionStatus.RUNNING, color = statusColor, modifier = Modifier.matchParentSize())
        }
    }
}

/**
 * Session clock. Reads the live flow itself so the once-a-second tick re-composes this one
 * label only — never the dashboard around it. Previews and screenshot tests inject a fixed
 * value through [LocalSessionSnapshot].
 */
@Composable
private fun ElapsedTimeLeaf(scaleFactor: Float) {
    val injected = LocalSessionSnapshot.current
    val live by ConnectionController.elapsedSeconds.collectAsState()
    val strings = LocalAppStrings.current
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = strings.DASHBOARD_SESSION_TIME,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = IosSecondaryLabel,
            fontSize = (9 * scaleFactor).sp,
            maxLines = 1,
        )
        Text(
            text = formatTime(injected?.elapsedSeconds ?: live),
            style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = Color.White,
            fontSize = (29 * scaleFactor).sp,
            maxLines = 1,
        )
    }
}

/** Upload/download totals of a running session — a leaf for the same reason as [ElapsedTimeLeaf]. */
@Composable
private fun SessionTrafficLeaf(scaleFactor: Float) {
    val injected = LocalSessionSnapshot.current
    val live by ConnectionController.sessionTraffic.collectAsState()
    val sessionTraffic = injected?.traffic ?: live
    val strings = LocalAppStrings.current
    // One-minute throughput window for the chart below the totals. Kept outside Compose state (a
    // plain ring buffer): the chart redraws on [tick], the numbers above it ease on their own, and
    // the card around them is never re-composed by the once-a-second traffic tick.
    val history = remember { SpeedHistory(capacity = 60) }
    val tick = remember { mutableStateOf(0) }
    LaunchedEffect(sessionTraffic) {
        history.push(SpeedSample(sessionTraffic.downloadSpeedBps, sessionTraffic.uploadSpeedBps))
        tick.value += 1
    }
    val downSpeed = rememberAnimatedNumber(sessionTraffic.downloadSpeedBps.toDouble())
    val upSpeed = rememberAnimatedNumber(sessionTraffic.uploadSpeedBps.toDouble())
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Design.radiusSm))
            .background(Design.inset)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TrafficValue(
                label = strings.DASHBOARD_UPLOAD,
                value = formatTrafficBytes(sessionTraffic.uploadedBytes),
                speed = upSpeed,
                color = IosActiveBlue,
                alignment = Alignment.Start,
                modifier = Modifier.weight(1f),
                scaleFactor = scaleFactor
            )
            TrafficValue(
                label = strings.DASHBOARD_DOWNLOAD,
                value = formatTrafficBytes(sessionTraffic.downloadedBytes),
                speed = downSpeed,
                color = IosActiveGreen,
                alignment = Alignment.End,
                modifier = Modifier.weight(1f),
                scaleFactor = scaleFactor
            )
        }
        Spacer(modifier = Modifier.height((6 * scaleFactor).dp))
        SpeedHistoryChart(
            history = history,
            tick = { tick.value },
            downColor = IosActiveGreen,
            upColor = IosActiveBlue,
            live = true,
            height = (46 * scaleFactor).dp,
        )
    }
}

@Composable
private fun TrafficValue(label: String, value: String, color: Color, alignment: Alignment.Horizontal, modifier: Modifier = Modifier, speed: Double = 0.0, scaleFactor: Float = 1f) {
    Column(modifier = modifier.heightIn(min = 38.dp), horizontalAlignment = alignment) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = IosSecondaryLabel,
            fontSize = (8 * scaleFactor).sp,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            fontSize = (12 * scaleFactor).sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        Text(
            text = if (speed > 0.5) formatSpeedValue(speed) else "0 B/s",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (speed > 0) color.copy(alpha = 0.7f) else IosSecondaryLabel.copy(alpha = 0.55f),
            fontSize = (8 * scaleFactor).sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
fun IosConfigChip(label: String, value: String, scaleFactor: Float = 1f) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = IosSecondaryLabel, fontSize = (8 * scaleFactor).sp, fontWeight = FontWeight.Bold)
        Text(text = value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White, fontSize = (10 * scaleFactor).sp)
    }
}

/** Breathing scale and halo size/alpha for [IosPowerButton]; constant while the button rests. */
private class PowerGlow(val breathingScale: Float, val glowScale: Float, val glowAlpha: Float)

@Composable
private fun rememberPowerGlow(active: Boolean, isWorking: Boolean, isConnected: Boolean): PowerGlow {
    if (!active) return remember { PowerGlow(1f, 1.2f, 0f) }
    val transition = rememberInfiniteTransition(label = "refinedGlow")
    val breathing by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (isWorking) 1.12f else 1f,
        animationSpec = infiniteRepeatable(tween(Motion.PERIOD_BREATH, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathingScale"
    )
    val scale by transition.animateFloat(
        initialValue = 1.2f,
        targetValue = if (isConnected) 1.8f else 1.5f,
        animationSpec = infiniteRepeatable(tween(Motion.PERIOD_BREATH * 2, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glowScale"
    )
    val alpha by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.02f,
        animationSpec = infiniteRepeatable(tween(Motion.PERIOD_BREATH * 2, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glowAlpha"
    )
    return PowerGlow(breathing, scale, alpha)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IosPowerButton(
    connectionStatus: ConnectionStatus,
    onToggle: () -> Unit,
    onRecover: () -> Unit = {},
    size: Dp = 140.dp
) {
    val isConnected = connectionStatus == ConnectionStatus.RUNNING
    val isWorking = connectionStatus == ConnectionStatus.STARTING ||
                    connectionStatus == ConnectionStatus.VALIDATING ||
                    connectionStatus == ConnectionStatus.RECONNECTING ||
                    connectionStatus == ConnectionStatus.STOPPING
    val isError = connectionStatus == ConnectionStatus.ERROR
    val canToggle = true

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scope = rememberCoroutineScope()

    // Breathing + halo run only while connecting or connected; an idle button animates nothing.
    val glow = rememberPowerGlow(active = isWorking || isConnected, isWorking = isWorking, isConnected = isConnected)
    val breathingScale = glow.breathingScale

    // The press is a crisp spring to a fixed target. The breathing is a separate multiplier applied on top of it
    // (never a spring's target: a value that changes every frame restarts the spring every frame — the
    // «sticks half-way» feel of the old button).
    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = Motion.PressSpring,
        label = "buttonScale"
    )

    val cornerRadiusPercent by animateFloatAsState(
        targetValue = if (isConnected || isWorking) 0.28f else 0.5f,
        animationSpec = Motion.SettleSpring,
        label = "cornerRadius"
    )

    val buttonColor by animateColorAsState(
        targetValue = when {
            isConnected -> IosActiveGreen
            isWorking -> IosScanningAmber
            isError -> IosErrorRed
            else -> IosActiveBlue
        },
        animationSpec = tween(durationMillis = 600),
        label = "buttonColor"
    )

    val glowScale = glow.glowScale
    val glowAlpha = glow.glowAlpha

    Box(
        modifier = Modifier
            .size(size * 2.5f),
        contentAlignment = Alignment.Center
    ) {
        if (isWorking || isConnected) {
            val pulseColor = buttonColor.copy(alpha = 0.45f)
            val glowShape = RoundedCornerShape(size * cornerRadiusPercent)

            Box(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = glowScale
                        scaleY = glowScale
                        alpha = glowAlpha
                    }
                    .background(pulseColor, glowShape)
            )

            if (isConnected) {
                Box(
                    modifier = Modifier
                        .size(size)
                        .graphicsLayer {
                            scaleX = glowScale * 0.75f
                            scaleY = glowScale * 0.75f
                            alpha = glowAlpha * 1.8f
                        }
                        .background(pulseColor, glowShape)
                )
            }
        }

        Surface(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = buttonScale * breathingScale
                    scaleY = buttonScale * breathingScale
                }
                .shadow(
                    elevation = if (isPressed) 6.dp else 24.dp,
                    shape = RoundedCornerShape(size * cornerRadiusPercent),
                    ambientColor = buttonColor.copy(alpha = 0.6f),
                    spotColor = buttonColor
                )
                .clip(RoundedCornerShape(size * cornerRadiusPercent))
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = canToggle,
                    onClick = {
                        scope.launch {
                            if (connectionStatus == ConnectionStatus.STOPPING) onRecover() else onToggle()
                        }
                    }
                ),
            color = buttonColor,
            tonalElevation = 14.dp
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.03f))
                )

                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.45f)
                )
            }
        }
    }
}

@Composable
fun CapsuleConnectButton(
    connectionStatus: ConnectionStatus,
    onToggle: () -> Boolean,
    modifier: Modifier = Modifier,
    scaleFactor: Float = 1f,
    onRecover: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val sf = scaleFactor.coerceIn(0.7f, 1.1f)
    val isConnected = connectionStatus == ConnectionStatus.RUNNING
    val isWorking = connectionStatus in setOf(
        ConnectionStatus.STARTING, ConnectionStatus.VALIDATING, ConnectionStatus.DATAPLANE_VALIDATED,
        ConnectionStatus.SOCKS_READY, ConnectionStatus.TUN_ACTIVE, ConnectionStatus.RECONNECTING, ConnectionStatus.STOPPING
    )
    val isError = connectionStatus == ConnectionStatus.ERROR
    val trackColor = when {
        isConnected -> IosActiveGreen
        isWorking -> IosScanningAmber
        isError -> IosErrorRed
        else -> IosGroupBg
    }
    val label = when {
        connectionStatus == ConnectionStatus.STOPPING -> strings.FORCE_STOP
        isWorking -> strings.CONNECTING_DOTS
        isConnected -> strings.DISCONNECT
        isError -> strings.RECONNECT
        else -> strings.CONNECT
    }
    Box(
        modifier = modifier
            .height((56 * sf).dp.coerceIn(48.dp, 64.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(trackColor)
            .clickable { if (connectionStatus == ConnectionStatus.STOPPING) onRecover() else onToggle() },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = (16 * sf).dp)
        ) {
            if (isWorking) {
                CircularProgressIndicator(modifier = Modifier.size((18 * sf).dp), color = Color.White, strokeWidth = 2.5.dp)
                Spacer(modifier = Modifier.width((8 * sf).dp))
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides if (strings is StringsFa) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Text(
                    text = label,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = ((if (strings is StringsFa) 13 else 14) * sf).coerceIn(11f, 15f).sp,
                    letterSpacing = (if (strings is StringsFa) 0.1f else 0.6f * sf).sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun WindowsSwipeSwitch(
    connectionStatus: ConnectionStatus,
    onToggle: () -> Boolean,
    modifier: Modifier = Modifier,
    scaleFactor: Float = 1f,
    onAdminCancelResetKey: Int = 0,
    onRecover: () -> Unit = {},
    onDraggingChanged: (Boolean) -> Unit = {},
    isSwipeMode: Boolean = true,
    turbo: Boolean = false,
    /** The status the whole dashboard shows: in TUNNEL mode a core without its TUN is not "connected". */
    effectiveStatus: ConnectionStatus = connectionStatus,
) {
    val strings = LocalAppStrings.current
    val shown = effectiveStatus
    val isConnected = shown == ConnectionStatus.RUNNING
    val isWorking = shown == ConnectionStatus.STARTING ||
            shown == ConnectionStatus.VALIDATING ||
            shown == ConnectionStatus.DATAPLANE_VALIDATED ||
            shown == ConnectionStatus.SOCKS_READY ||
            shown == ConnectionStatus.TUN_ACTIVE ||
            shown == ConnectionStatus.RECONNECTING ||
            shown == ConnectionStatus.STOPPING
    val isError = shown == ConnectionStatus.ERROR || shown == ConnectionStatus.FAILED
    val canSwipe = true
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val latestOnToggle by rememberUpdatedState(onToggle)
    val latestOnRecover by rememberUpdatedState(onRecover)
    val latestConnectionStatus by rememberUpdatedState(shown)
    val latestIsConnected by rememberUpdatedState(isConnected)
    val latestIsWorking by rememberUpdatedState(isWorking)
    val trackColor by animateColorAsState(
        targetValue = when {
            isConnected -> IosActiveGreen
            isWorking -> IosScanningAmber
            isError -> IosErrorRed
            else -> IosGroupBg
        }, label = "trackColor"
    )
    val text = when (shown) {
        ConnectionStatus.STARTING -> if (turbo) strings.STATUS_TURBO_CONNECTING else strings.FINDING_SERVERS
        ConnectionStatus.VALIDATING -> strings.VALIDATING
        ConnectionStatus.DATAPLANE_VALIDATED, ConnectionStatus.SOCKS_READY, ConnectionStatus.TUN_ACTIVE -> strings.CONNECTING_DOTS
        ConnectionStatus.RECONNECTING -> strings.STATUS_RECONNECTING
        ConnectionStatus.STOPPING -> strings.STATUS_SWIPE_FORCE_STOP
        ConnectionStatus.RUNNING -> if (isSwipeMode) strings.SWIPE_TO_DISCONNECT else strings.TAP_TO_DISCONNECT
        ConnectionStatus.ERROR, ConnectionStatus.FAILED -> if (isSwipeMode) strings.SWIPE_TO_RECONNECT else strings.TAP_TO_RECONNECT
        ConnectionStatus.STOPPED -> if (isSwipeMode) strings.SWIPE_TO_CONNECT else strings.TAP_TO_CONNECT
    }
    // Idle hint: the thumb nudges toward its action twice when the control settles, then rests.
    // Nothing loops here — a resting switch costs no frames.
    val hintNudge = remember { Animatable(0f) }
    LaunchedEffect(isConnected, isWorking) {
        if (isWorking) {
            hintNudge.snapTo(0f)
        } else {
            val toward = if (isConnected) -10f else 10f
            repeat(2) {
                hintNudge.animateTo(toward, tween(350, easing = FastOutSlowInEasing))
                hintNudge.animateTo(0f, tween(350, easing = FastOutSlowInEasing))
            }
        }
    }
    val sf = scaleFactor.coerceIn(0.7f, 1.1f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(
        modifier = modifier
            .widthIn(min = (280 * sf).dp, max = (360 * sf).dp)
            .height((64 * sf).dp.coerceIn(52.dp, 72.dp))
            // While the tunnel is up the switch breathes a soft halo (its own layer; nothing recomposes for it).
            .breathingGlow(color = trackColor, radius = (72 * sf).dp, active = isConnected)
            .shadow(
                elevation = if (isConnected) 28.dp else 14.dp,
                shape = RoundedCornerShape(36.dp),
                ambientColor = trackColor.copy(alpha = 0.25f),
                spotColor = trackColor.copy(alpha = if (isConnected) 0.75f else 0.35f),
            )
            .clip(RoundedCornerShape(36.dp))
            .background(Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        val maxWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() }
        val thumbSize = (48 * sf).dp.coerceIn(42.dp, 56.dp)
        val thumbPx = with(androidx.compose.ui.platform.LocalDensity.current) { thumbSize.toPx() }
        val horizontalPadding = (8 * sf).dp
        val paddingPx = with(androidx.compose.ui.platform.LocalDensity.current) { horizontalPadding.toPx() }
        val maxDrag = (maxWidthPx - thumbPx - paddingPx * 2).coerceAtLeast(0f)
        // The drag fraction is a function of the thumb's live position; it is read where it is drawn (the track's
        // colour), never in composition — a drag used to recompose the whole switch on every pointer move.
        fun dragFractionNow(): Float = when {
            !canSwipe || maxDrag == 0f -> 0f
            isConnected -> (1f - offsetX.value / maxDrag).coerceIn(0f, 1f)
            isWorking -> (offsetX.value / maxDrag).coerceIn(0f, 1f)
            else -> 0f
        }
        // Only the crossing of the threshold (the label switching to "release to disconnect") is a state change.
        val isDisconnectDrag by remember(isConnected, isWorking, canSwipe, maxDrag) {
            derivedStateOf { (isConnected || isWorking) && isDragging && dragFractionNow() > 0.05f }
        }
    // What a completed gesture (a swipe past the threshold, or a tap) does: toggle, then settle the thumb.
    val commitToggle: () -> Unit = {
        scope.launch {
            val success = if (latestConnectionStatus == ConnectionStatus.STOPPING) {
                latestOnRecover()
                true
            } else latestOnToggle()
            val settle = Motion.SettleSpring
            when {
                success && latestIsWorking -> offsetX.animateTo(0f, settle)
                success -> offsetX.animateTo(if (!latestIsConnected) maxDrag else 0f, settle)
                else -> offsetX.animateTo(if (latestIsConnected) maxDrag else 0f, settle)
            }
        }
    }

        LaunchedEffect(isConnected, isWorking, maxDrag) {
            if (isDragging) return@LaunchedEffect
            if (isWorking) {
                offsetX.snapTo(if (isConnected) maxDrag else 0f)
            } else {
                offsetX.animateTo(
                    targetValue = if (isConnected) maxDrag else 0f,
                    animationSpec = Motion.SettleSpring
                )
            }
        }
        LaunchedEffect(onAdminCancelResetKey) {
            if (!isConnected && !isWorking && offsetX.value != 0f && !isDragging) {
                offsetX.animateTo(0f, Motion.SettleSpring)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(36.dp))
                .background(trackColor)
                // The track reddens with the drag, drawn in the draw phase from the thumb's live position.
                .drawBehind {
                    val f = if ((isConnected || isWorking) && isDragging) dragFractionNow() else 0f
                    if (f > 0f) drawRect(color = lerp(trackColor, IosErrorRed, f))
                }
                // A tap anywhere on the switch toggles too: the swipe is the gesture, not the only way in.
                .pointerInput(canSwipe) {
                    if (!canSwipe) return@pointerInput
                    detectTapGestures { commitToggle() }
                },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides if (strings is StringsFa) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Text(
                    text = if (isDisconnectDrag) strings.RELEASE_TO_DISCONNECT else text,
                    color = Color.White.copy(alpha = 0.95f),
                    fontWeight = FontWeight.Bold,
                    fontSize = ((if (strings is StringsFa) 10 else 11) * sf).coerceIn(9f, 12f).sp,
                    letterSpacing = (if (strings is StringsFa) 0.15f else 0.6f * sf).sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = ((if (strings is StringsFa) 50 else 56) * sf).dp)
                )
            }
        }

        // The idle nudge is read in the layout lambda, so its 1.4 s of motion never recomposes the switch.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = horizontalPadding)
                .offset {
                    val hint = if (!isDragging && !isWorking) { if (!isConnected) hintNudge.value else -hintNudge.value } else 0f
                    androidx.compose.ui.unit.IntOffset((offsetX.value + hint).toInt(), 0)
                }
                .size(thumbSize)
                .shadow(8.dp, CircleShape, clip = false, spotColor = Color.Black.copy(alpha = 0.5f))
                .clip(CircleShape)
                .background(Color(0xFFE6E8EC))
                .border(1.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
                .pointerInput(canSwipe, maxDrag) {
                        if (!canSwipe) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { isDragging = true; onDraggingChanged(true) },
                            onDragEnd = {
                                isDragging = false
                                onDraggingChanged(false)
                                scope.launch {
                                    val threshold = if (latestIsWorking) maxDrag * 0.25f else maxDrag * 0.5f
                                    val shouldTrigger = if (latestIsWorking) {
                                        if (!latestIsConnected) offsetX.value > threshold else offsetX.value < maxDrag - threshold
                                    } else {
                                        if (!latestIsConnected) offsetX.value > threshold else offsetX.value < threshold
                                    }
                                    if (shouldTrigger) {
                                        val success = if (latestConnectionStatus == ConnectionStatus.STOPPING) {
                                            latestOnRecover()
                                            true
                                        } else latestOnToggle()
                                        if (success) {
                                            if (latestIsWorking) {
                                                offsetX.animateTo(0f, Motion.SettleSpring)
                                            } else {
                                                offsetX.animateTo(
                                                    if (!latestIsConnected) maxDrag else 0f,
                                                    Motion.SettleSpring
                                                )
                                            }
                                        } else {
                                            offsetX.animateTo(
                                                if (latestIsConnected) maxDrag else 0f,
                                                Motion.SettleSpring
                                            )
                                        }
                                    } else {
                                        offsetX.animateTo(
                                            if (latestIsConnected) maxDrag else 0f,
                                            animationSpec = Motion.SettleSpring
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                onDraggingChanged(false)
                                scope.launch {
                                    offsetX.animateTo(
                                        if (latestIsConnected) maxDrag else 0f,
                                        Motion.SettleSpring
                                    )
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                // One launch per move is cheap (snapTo cancels the previous one); what used to cost
                                // was the recomposition of the whole switch per move, which is gone (dragFractionNow).
                                val next = (offsetX.value + dragAmount).coerceIn(0f, maxDrag)
                                scope.launch { offsetX.snapTo(next) }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isWorking && !isDragging) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        // The track colour (the red tint exists only during a drag, when the spinner is not shown).
                        color = trackColor,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        imageVector = if (isConnected || isWorking) Icons.AutoMirrored.Filled.ArrowBack else Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = if (isConnected) Design.accentDeep else if (isError) Design.red else Design.accentDeep,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        if (!isWorking && !isConnected) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 24.dp)
                    // The drag fraction and the nudge are read in the layer: a drag moves this arrow and the
                    // thumb's layer only — the switch itself is not recomposed per pointer move.
                    .graphicsLayer {
                        val connectFraction = if (maxDrag > 0f) (offsetX.value / maxDrag).coerceIn(0f, 1f) else 0f
                        alpha = if (isDragging) (1f - connectFraction).coerceIn(0f, 1f) else 1f
                        translationX = if (isDragging) connectFraction * 40f else hintNudge.value * (if (isConnected) -1f else 1f) * 0.6f
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) { idx ->
                    val alpha = 0.35f + idx * 0.3f
                    Box(
                        modifier = Modifier
                            .padding(start = if (idx == 0) 0.dp else 3.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = alpha.coerceIn(0.3f, 1f)))
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp).padding(start = 4.dp)
                )
            }
        }
    }
    }
}

@Composable
fun IosConnectionModeSegmentedControl(
    selectedMode: ConnectionMode,
    onModeSelected: (ConnectionMode) -> Unit,
    enabled: Boolean = true,
    scaleFactor: Float = 1f
) {
    val strings = LocalAppStrings.current
    val modes = listOf(
        ConnectionMode.TUNNEL to strings.TUN_MODE,
        ConnectionMode.SYSTEM_PROXY to strings.SYSTEM_PROXY,
        ConnectionMode.PROXY_ONLY to strings.PROXY_ONLY
    )
    Surface(
        modifier = Modifier.lockedFeedback(locked = !enabled).fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = IosCardBg,
        shadowElevation = 8.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(IosCardBg)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            modes.forEach { (mode, label) ->
                val selected = mode == selectedMode
                val bg by animateColorAsState(
                    targetValue = if (selected) IosActiveBlue else Color.Transparent,
                    animationSpec = tween(250), label = "modeBg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) Color.White else IosSecondaryLabel,
                    animationSpec = tween(250), label = "modeText"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height((36 * scaleFactor).dp)
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .shadow(
                            elevation = if (selected) 10.dp else 0.dp,
                            shape = RoundedCornerShape(50),
                            spotColor = IosActiveBlue.copy(alpha = 0.4f),
                            ambientColor = IosActiveBlue.copy(alpha = 0.3f)
                        )
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = enabled) { onModeSelected(mode) }
                        .graphicsLayer { alpha = if (enabled || selected) 1f else 0.45f }
                        .testTag("connection_mode_${mode.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.White.copy(alpha = 0.03f))
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = textColor,
                        fontSize = (10 * scaleFactor).sp,
                        letterSpacing = 0.3.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun IosProtocolSegmentedControl(
    selectedProtocol: AetherProtocol,
    onProtocolSelected: (AetherProtocol) -> Unit,
    enabled: Boolean = true,
    allowedProtocols: Set<AetherProtocol>? = null,
    scaleFactor: Float = 1f
) {
    GlassCard(
            modifier = Modifier.lockedFeedback(locked = !enabled).fillMaxWidth(),
            cornerRadius = Design.radiusXl,
            containerColor = Design.glassFillStrong,
            elevation = 12.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AetherProtocol.entries.forEach { proto ->
                    val selected = proto == selectedProtocol
                    val itemEnabled = enabled && (allowedProtocols == null || proto in allowedProtocols)
                    val textColor by animateColorAsState(
                        targetValue = if (selected) Color.White else IosSecondaryLabel,
                        animationSpec = tween(250), label = "protoText"
                    )
                    val pillAlpha by animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = tween(250), label = "protoPillAlpha"
                    )
                    val label = if (proto == AetherProtocol.ZERO_TRUST) "Z-TRUST" else proto.displayName.split(" ")[0].uppercase()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((36 * scaleFactor).dp)
                            .clip(RoundedCornerShape(50))
                            .shadow(
                                elevation = if (selected) 10.dp else 0.dp,
                                shape = RoundedCornerShape(50),
                                spotColor = IosActiveBlue.copy(alpha = 0.4f),
                                ambientColor = IosActiveBlue.copy(alpha = 0.3f)
                            )
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = itemEnabled) { onProtocolSelected(proto) }
                            .graphicsLayer { alpha = if (itemEnabled || selected) 1f else 0.45f }
                            .testTag("protocol_${proto.rawValue}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (pillAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = pillAlpha }
                                    .background(Design.accent)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = pillAlpha }
                                    .background(Color.White.copy(alpha = 0.03f))
                            )
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = textColor,
                            fontSize = (10 * scaleFactor).sp,
                            letterSpacing = 0.3.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
}

/** "3.4" for 3.42 and "0.8" for 820 ms - pure Kotlin (commonMain has no String.format). */
private fun formatTenths(value: Float): String {
    val tenths = (value * 10f).toInt().coerceAtLeast(1)
    return "${tenths / 10}.${tenths % 10}"
}

private fun formatConnectSeconds(ms: Long): String {
    val tenths = (ms / 100L).toInt()
    return "${tenths / 10}.${tenths % 10}"
}

private fun formatTime(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60

    fun pad(n: Long) = if (n < 10) "0$n" else n.toString()
    return "${pad(h)}:${pad(m)}:${pad(s)}"
}

private fun formatTrafficBytes(bytes: Long): String {
    val safeBytes = bytes.coerceAtLeast(0).coerceAtMost(9_000_000_000_000_000L)
    val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
    var value = safeBytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex += 1
    }
    val roundedValue = (value * 100).toLong() / 100.0
    return if (unitIndex == 0) {
        "$safeBytes ${units[unitIndex]}"
    } else {
        val formatted = if (roundedValue >= 100) "${roundedValue.toLong()}" else "$roundedValue"
        "$formatted ${units[unitIndex]}"
    }
}

private fun formatSpeedValue(bytesPerSec: Double): String {
    return when {
        bytesPerSec >= 1024.0 * 1024.0 * 1024.0 * 1024.0 -> "${"%.1f".format(bytesPerSec / (1024.0 * 1024.0 * 1024.0 * 1024.0))} TB/s"
        bytesPerSec >= 1024.0 * 1024.0 * 1024.0 -> "${"%.1f".format(bytesPerSec / (1024.0 * 1024.0 * 1024.0))} GB/s"
        bytesPerSec >= 1024.0 * 1024.0 -> "${"%.1f".format(bytesPerSec / (1024.0 * 1024.0))} MB/s"
        bytesPerSec >= 1024.0 -> "${"%.0f".format(bytesPerSec / 1024.0)} KB/s"
        else -> "${"%.0f".format(bytesPerSec)} B/s"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PsiphonOptionsSheet(
    config: AetherConfig,
    onUpdateConfig: (AetherConfig) -> Unit,
    onDismiss: () -> Unit,
    scaleFactor: Float
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val strings = LocalAppStrings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = IosCardBg,
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.6f)
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(strings.PSIPHON_OPTIONS_TITLE, fontWeight = FontWeight.Bold, fontSize = (18 * scaleFactor).sp, color = Color.White)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    when (config.protocol) {
                        AetherProtocol.MASQUE -> strings.PSIPHON_OPTIONS_SUBTITLE_MASQUE
                        else -> strings.PSIPHON_OPTIONS_SUBTITLE_WG
                    },
                    color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp
                )
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.Black)) { Column {
                IosSwitchRow(icon = Icons.Default.Shield,
                     iconBg = IosActiveGreen,
                     title = strings.PSIPHON_ONLY,
                     subtitle = strings.PSIPHON_ONLY_SUB,
                     checked = config.psiphonOnly,
                     onCheckedChange = { onUpdateConfig(config.copy(psiphonOnly = it)) },
                    testTag = "switch_psiphon_only")
                val availableRegions by PsiphonEgressRegistry.availableRegions.collectAsStateWithLifecycle()
                if (!config.psiphonOnly) {
                AppDivider()
                val outerOptions = listOf("MASQUE", "WireGuard", "Gool")
                val outerValues = listOf("masque", "wg", "gool")
                val currentOuter = when (config.psiphonChainOuter) { "wg" -> "WireGuard"; "gool" -> "Gool"; else -> "MASQUE" }
                IosPickerRow(icon = Icons.Default.VpnLock,
                     iconBg = AppPalette.statusConnected,
                     title = strings.OUTER_PROTOCOL,
                     value = currentOuter,
                     options = outerOptions,
                    onOptionSelected = { idx -> val outer = outerValues[idx]
                         val proto = when (outer) { "wg" -> AetherProtocol.WG
                         "gool" -> AetherProtocol.GOOL
                         else -> AetherProtocol.MASQUE }
                        onUpdateConfig(config.copy(psiphonChainOuter = outer, protocol = proto)) })
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(when (config.psiphonChainOuter) { "wg" -> strings.PSIPHON_SHEET_OUTER_DESC_WG
                         "gool" -> strings.PSIPHON_SHEET_OUTER_DESC_GOOL
                        else -> strings.PSIPHON_SHEET_OUTER_DESC_MASQUE }, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (16 * scaleFactor).sp)
                }
                if (config.protocol == AetherProtocol.MASQUE && config.psiphonEnabled) {
                    AppDivider()
                    val orderOptions = listOf("Psiphon first", "MASQUE first", "Auto")
                    val orderValues = listOf("psiphon_first", "masque_first", "auto")
                    val currentOrder = when (config.psiphonMasqueOrder) { "masque_first" -> "MASQUE first"; "auto" -> "Auto"; else -> "Psiphon first" }
                    IosPickerRow(icon = Icons.Default.SwapHoriz,
                         iconBg = Color(0xFF30B0C7),
                         title = strings.MASQUE_ORDER,
                         value = currentOrder,
                         options = orderOptions,
                        onOptionSelected = { idx -> onUpdateConfig(config.copy(psiphonMasqueOrder = orderValues[idx])) })
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(when (config.psiphonMasqueOrder) { "masque_first" -> strings.PSIPHON_SHEET_ORDER_DESC_MASQUE_FIRST
                             "auto" -> strings.PSIPHON_SHEET_ORDER_DESC_AUTO
                            else -> strings.PSIPHON_SHEET_ORDER_DESC_PSIPHON_FIRST }, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (16 * scaleFactor).sp)
                    }
                }
                val isWgFamily = config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL
                if (!isWgFamily && config.protocol != AetherProtocol.MASQUE) {
                    AppDivider()
                    val chainModes = listOf(PsiphonChainMode.AUTO, PsiphonChainMode.FALLBACK, PsiphonChainMode.ALWAYS)
                    val chainLabels = mapOf(PsiphonChainMode.AUTO to "Auto", PsiphonChainMode.FALLBACK to "Fallback", PsiphonChainMode.ALWAYS to "Always")
                    IosPickerRow(icon = Icons.Default.Sync,
                         iconBg = AppPalette.accent,
                         title = strings.PSIPHON_CHAIN_MODE,
                         value = chainLabels[config.psiphonChainMode] ?: strings.CHAIN_MODE_AUTO,
                         options = chainModes.map { chainLabels[it]!! },
                        onOptionSelected = { idx -> onUpdateConfig(config.copy(psiphonChainMode = chainModes[idx])) })
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        val modeDesc = when (config.psiphonChainMode) {
                            PsiphonChainMode.AUTO -> strings.PSIPHON_SHEET_CHAIN_DESC_AUTO
                            PsiphonChainMode.FALLBACK -> strings.PSIPHON_SHEET_CHAIN_DESC_FALLBACK
                            PsiphonChainMode.ALWAYS -> strings.PSIPHON_SHEET_CHAIN_DESC_ALWAYS
                        }
                        Text(modeDesc, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (16 * scaleFactor).sp)
                    }
                } else {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(strings.PSIPHON_SHEET_WG_ALWAYS_VIA, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (16 * scaleFactor).sp)
                    }
                }
                AppDivider()
                val selectedRegion = config.psiphonEgressRegion.trim().uppercase()
                val regionCodes = buildList {
                    add("")
                    addAll(availableRegions)
                    if (selectedRegion.isNotEmpty() && selectedRegion !in availableRegions) add(selectedRegion)
                }
                val regionOptions = regionCodes.map { CountryNames.label(it) }
                IosPickerRow(icon = Icons.Default.Public,
                     iconBg = Color(0xFF30B0C7),
                     title = strings.EXIT_COUNTRY,
                     value = CountryNames.label(selectedRegion),
                     options = regionOptions,
                    onOptionSelected = { idx -> onUpdateConfig(config.copy(psiphonEgressRegion = regionCodes[idx])) })
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(strings.PSIPHON_SHEET_EXIT_AUTO, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (16 * scaleFactor).sp)
                }
                if (isWgFamily) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text(strings.PSIPHON_SHEET_EGRESS_WARN_WG, color = Color(0xFFFFCC00), fontSize = (11 * scaleFactor).sp, lineHeight = (15 * scaleFactor).sp)
                    }
                }
                }
            } }
            if (!config.psiphonOnly) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.Black)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(strings.HOW_IT_WORKS, fontWeight = FontWeight.Bold, color = Color.White, fontSize = (14 * scaleFactor).sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(when (config.psiphonChainOuter) { "wg" -> strings.PSIPHON_SHEET_HOW_WG
                         "gool" -> strings.PSIPHON_SHEET_HOW_GOOL
                        else -> strings.PSIPHON_SHEET_HOW_MASQUE }, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (17 * scaleFactor).sp)
                }
            }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TorOptionsSheet(
    config: AetherConfig,
    onUpdateConfig: (AetherConfig) -> Unit,
    onDismiss: () -> Unit,
    scaleFactor: Float
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val strings = LocalAppStrings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = IosCardBg,
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.6f)
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(strings.TOR_OPTIONS_TITLE, fontWeight = FontWeight.Bold, fontSize = (18 * scaleFactor).sp, color = Color.White)
                Spacer(modifier = Modifier.height(4.dp))
                Text(strings.TOR_OPTIONS_SUBTITLE, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp)
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.Black)) { Column {
                val torModes = listOf(TorMode.TOR, TorMode.TOR_REVERSE, TorMode.TOR_ONLY)
                val torLabels = mapOf(TorMode.TOR to strings.TOR_MODE_CHAIN, TorMode.TOR_REVERSE to strings.TOR_MODE_REVERSE, TorMode.TOR_ONLY to strings.TOR_MODE_ONLY)
                IosPickerRow(icon = Icons.Default.VpnLock,
                     iconBg = AppPalette.statusConnected,
                     title = strings.TOR_MODE,
                     value = torLabels[config.torMode] ?: strings.TOR_MODE_CHAIN,
                     options = torModes.map { torLabels[it]!! },
                    onOptionSelected = { idx -> onUpdateConfig(config.copy(torMode = torModes[idx])) })
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(when (config.torMode) { TorMode.TOR_REVERSE -> strings.TOR_MODE_DESC_REVERSE
                         TorMode.TOR_ONLY -> strings.TOR_MODE_DESC_ONLY
                        else -> strings.TOR_MODE_DESC_CHAIN }, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (16 * scaleFactor).sp)
                }
                AppDivider()
                IosInputFieldRow(icon = Icons.Default.Dns,
                     iconBg = IosSecondaryLabel,
                     label = strings.TOR_BIND_PORT,
                     value = config.torBindPort,
                     onValueChange = { onUpdateConfig(config.copy(torBindPort = it.filter { c -> c.isDigit() }.take(5))) },
                     placeholder = "3081",
                     keyboardType = KeyboardType.Number,
                    testTag = "tor_bind_port_input")
                AppDivider()
                val bridgeModes = listOf("auto", "force", "off")
                val bridgeLabels = mapOf("auto" to strings.TOR_BRIDGES_AUTO, "force" to strings.TOR_BRIDGES_FORCE, "off" to strings.TOR_BRIDGES_OFF)
                val currentBridges = when (config.torBridgesMode) { "force" -> "force"; "off" -> "off"; else -> "auto" }
                IosPickerRow(icon = Icons.Default.Sync,
                     iconBg = AppPalette.accent,
                     title = strings.TOR_BRIDGES,
                     value = bridgeLabels[currentBridges] ?: strings.TOR_BRIDGES_AUTO,
                     options = bridgeModes.map { bridgeLabels[it]!! },
                    onOptionSelected = { idx -> onUpdateConfig(config.copy(torBridgesMode = bridgeModes[idx])) })
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(strings.TOR_BRIDGES_DESC, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (16 * scaleFactor).sp)
                }
                AppDivider()
                IosInputFieldRow(icon = Icons.Default.ContentCopy,
                     iconBg = IosSecondaryLabel,
                     label = strings.TOR_MANUAL_BRIDGES,
                     value = config.torBridgeLines,
                     onValueChange = { onUpdateConfig(config.copy(torBridgeLines = it)) },
                     placeholder = "obfs4 1.2.3.4:443 ...",
                    testTag = "tor_bridges_input")
                AppDivider()
                IosInputFieldRow(icon = Icons.Default.Public,
                     iconBg = Color(0xFF30B0C7),
                     label = strings.TOR_COUNTRY,
                     value = config.torCountry,
                     onValueChange = { onUpdateConfig(config.copy(torCountry = it.filter { c -> c.isLetter() }.take(2).lowercase())) },
                     placeholder = "ir",
                    testTag = "tor_country_input")
                AppDivider()
                IosInputFieldRow(icon = Icons.Default.Settings,
                     iconBg = IosSecondaryLabel,
                     label = strings.TOR_PT_DIR,
                     value = config.torPtDir,
                     onValueChange = { onUpdateConfig(config.copy(torPtDir = it.trim())) },
                     placeholder = "/path/to/pt",
                    testTag = "tor_pt_dir_input")
            } }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.Black)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(strings.HOW_IT_WORKS, fontWeight = FontWeight.Bold, color = Color.White, fontSize = (14 * scaleFactor).sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(strings.TOR_HOW, color = IosSecondaryLabel, fontSize = (12 * scaleFactor).sp, lineHeight = (17 * scaleFactor).sp)
                }
            }
        }
        }
    }
}

/** One-tap extra layers for MASQUE: ECH (hidden SNI) and Cloak (anti-DPI). */
@Composable
private fun ExtraLayerChips(
    config: AetherConfig,
    enabled: Boolean,
    onUpdateConfig: (AetherConfig) -> Unit,
    scaleFactor: Float,
) {
    val strings = LocalAppStrings.current
    val chips = buildList {
        add(Triple(strings.LAYER_ECH, config.echEnabled, "ech"))
        if (config.h2Mode) add(Triple(strings.LAYER_CLOAK, config.cloakEnabled, "cloak"))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chips.forEach { (label, on, key) ->
            LayerChip(
                label = label,
                active = on,
                enabled = enabled,
                onClick = {
                    onUpdateConfig(if (key == "ech") config.copy(echEnabled = !on) else config.copy(cloakEnabled = !on))
                },
                modifier = Modifier.weight(1f),
                scaleFactor = scaleFactor,
            )
        }
    }
}

/** The tunnel stack carrying traffic right now — protocol, carrier, obfuscation, extras. */
@Composable
private fun ActiveLayersStrip(config: AetherConfig, scaleFactor: Float) {
    val strings = LocalAppStrings.current
    val tags = buildList {
        add(config.protocol.name)
        if (config.protocol == AetherProtocol.MASQUE) add(if (config.h2Mode) "HTTP/2" else "HTTP/3")
        if (config.noise != AetherNoise.OFF) add("Noise ${config.noise.rawValue.uppercase()}")
        add("Scan ${config.scanMode.rawValue.replaceFirstChar { it.uppercase() }}")
        if (config.echEnabled) add("ECH")
        if (config.cloakEnabled && config.protocol == AetherProtocol.MASQUE && config.h2Mode) add("Cloak")
        if (config.mimEnabled && config.protocol == AetherProtocol.MASQUE) add("MIM")
        if (config.h2Fragment) add("TLS fragment")
        if (config.perfProfile == AetherPerfProfile.HIGH || config.perfProfile == AetherPerfProfile.AUTO) add("Perf HIGH")
        add("MTU ${config.mtu}")
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = strings.LAYERS_ACTIVE,
            color = Design.secondaryText,
            fontSize = (11 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tags.forEachIndexed { i, tag -> StaggeredAppear(index = i, stepMillis = 40, distance = 8.dp) { LayerTag(tag, scaleFactor) } }
        }
    }
}

@Composable
private fun LayerTag(text: String, scaleFactor: Float) {
    Text(
        text = text,
        color = Design.secondaryText,
        fontSize = (11 * scaleFactor).sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Design.surface)
            .border(1.dp, Design.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
