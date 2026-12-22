package com.dynova.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.core.IntentLauncherHelper
import com.dynova.core.TimeFormatter
import com.dynova.designsystem.ConcertPalette
import com.dynova.designsystem.DynovaColorSchemes
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaEmptyState
import com.dynova.designsystem.DynovaGlassSkeleton
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.DynovaModalSheet
import com.dynova.designsystem.DynovaMusicSeekBar
import com.dynova.designsystem.DynovaMusicVisualizer
import com.dynova.designsystem.DynovaPalette
import com.dynova.designsystem.DynovaPreviewAccents
import com.dynova.designsystem.DynovaRadius
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaSlider
import com.dynova.designsystem.DynovaSpacing
import com.dynova.designsystem.DynovaSpinningVinylDisc
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTextField
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.DynovaInlineVolumeBar
import com.dynova.designsystem.DynovaWaveform
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassCard
import com.dynova.designsystem.GlassChip
import com.dynova.designsystem.GlassElevationLevel
import com.dynova.designsystem.GlassHeroCard
import com.dynova.designsystem.GlassIconBubble
import com.dynova.designsystem.StaggeredEntrance
import com.dynova.designsystem.dynovaEdgeLightShow
import com.dynova.designsystem.dynovaPressable
import com.dynova.domain.repository.HistoryStorageStatus
import com.dynova.domain.engine.PlaybackPositionCalculator
import com.dynova.domain.model.AnimationSpeedPreset
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.EdgeLightShowMode
import com.dynova.domain.model.InstalledAppInfo
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.MusicVisualizerStyle
import com.dynova.domain.model.NotificationEntryStyle
import com.dynova.domain.model.NotificationFilterMode
import com.dynova.domain.model.PerAppBehavior
import com.dynova.domain.model.PerAppRule
import com.dynova.domain.model.PrivacyMode
import androidx.activity.compose.BackHandler
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.overlay.AppPackageBadge
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.MusicArtworkView
import com.dynova.overlay.TestScenario
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

// ============================================================================
// 1. DASHBOARD SCREEN (Flagship Overview + Live Interactive Capsule Preview)
// ============================================================================

@Composable
internal fun DashboardScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp,
    onNavigate: (DynovaScreen) -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenListenerSettings: () -> Unit
) {
    val coord = deps.coordinator
    val settings by coord.settingsRepository.settings.collectAsState()
    val stats by coord.settingsRepository.dailyStats.collectAsState()
    val presentation by coord.presentation.collectAsState()
    val qaState by coord.quickActionState.collectAsState()
    val permissions by deps.permissionRepository.permissions.collectAsState()
    val health by coord.diagnostics.health.collectAsState()
    val battery by coord.batteryMonitor.batteryState.collectAsState()
    val activeTest by coord.activeTestScenario.collectAsState()
    val screenOn by coord.batteryMonitor.isScreenInteractive.collectAsState()

    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian
    val config = LocalConfiguration.current
    val previewMaxW = (config.screenWidthDp.dp - 64.dp).coerceIn(220.dp, 380.dp)

    DynovaPageColumn(
        title = "DYNOVA",
        subtitle = if (isFa) "استودیو موسیقی و اعلان فراگیر • نسخه 6.0.5" else "PRO MUSIC & UNIVERSAL NOTIFICATIONS • V6.0.5",
        bottomInset = bottomInset,
        trailingHeader = {
            GlassIconBubble(
                icon = DynovaIcons.Sliders,
                modifier = Modifier.dynovaPressable { onNavigate(DynovaScreen.CUSTOMIZATION) }
            )
        }
    ) {
        // Stagger 0: Live Interactive Dynamic Island Preview Stage
        item(key = "live_preview") {
            StaggeredEntrance(index = 0) {
                GlassCard(
                    level = GlassElevationLevel.Level1,
                    cornerRadius = DynovaRadius.CardLarge,
                    contentPadding = PaddingValues(DynovaSpacing.CardPadding)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DynovaText(
                            text = if (isFa) "پیش‌نمایش زنده و تعاملی" else "LIVE INTERACTIVE CAPSULE",
                            style = DynovaTheme.typography.caption,
                            color = colors.textSecondary
                        )
                        val stateBadge = if (isFa) {
                            when (presentation.displayState) {
                                IslandDisplayState.MINIMAL -> "آماده‌باش"
                                IslandDisplayState.COMPACT -> "فشرده"
                                IslandDisplayState.EXPANDED -> "بازشده"
                                IslandDisplayState.INTERACTIVE -> "تعاملی"
                                IslandDisplayState.MULTI_ACTIVITY -> "دوقلو"
                                IslandDisplayState.HIDDEN -> "مخفی"
                            }
                        } else {
                            presentation.displayState.name
                        }
                        DynovaText(
                            text = stateBadge,
                            style = DynovaTheme.typography.captionTabular,
                            color = colors.textHeadline
                        )
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space20))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = DynovaSpacing.Space8),
                        contentAlignment = Alignment.Center
                    ) {
                        DynovaIslandCapsule(
                            presentation = presentation,
                            settings = settings,
                            coordinator = coord,
                            artworkCache = coord.artworkCache,
                            quickActionState = qaState,
                            screenInteractive = screenOn,
                            maxAvailableWidth = previewMaxW,
                            isInlinePreview = true,
                            liveBatteryPercent = battery?.percentage
                        )
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space16))
                    val cinemaRunning by coord.isCinemaRunning.collectAsState()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                    ) {
                        val isCurrentlyExpanded = presentation.displayState == IslandDisplayState.EXPANDED ||
                            presentation.displayState == IslandDisplayState.INTERACTIVE
                        GlassChip(
                            label = if (isCurrentlyExpanded) {
                                if (isFa) "فشرده" else "Compact"
                            } else {
                                if (isFa) "بازکردن" else "Expand"
                            },
                            selected = isCurrentlyExpanded,
                            icon = DynovaIcons.Island,
                            onClick = {
                                coord.setDisplayState(
                                    if (isCurrentlyExpanded) IslandDisplayState.COMPACT
                                    else IslandDisplayState.EXPANDED
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        GlassChip(
                            label = if (cinemaRunning) {
                                if (isFa) "توقف" else "Stop"
                            } else {
                                if (isFa) "دموی زنده" else "Live Show"
                            },
                            selected = cinemaRunning,
                            icon = DynovaIcons.Aurora,
                            onClick = { coord.toggleCinemaShowcase() },
                            modifier = Modifier.weight(1.08f)
                        )
                        GlassChip(
                            label = if (isFa) "اندازه" else "Size",
                            selected = false,
                            icon = DynovaIcons.Move,
                            onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) },
                            modifier = Modifier.weight(0.9f)
                        )
                    }
                }
            }
        }

        // Stagger 1: Multi-layer Hero Status Card
        item(key = "hero_status") {
            StaggeredEntrance(index = 1) {
                GlassHeroCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)
                        ) {
                            DynovaText(
                                text = if (isFa) "هسته چندموتوره داینامیک آیلند" else "Multi-Engine Dynamic Island",
                                style = DynovaTheme.typography.title,
                                color = colors.textHeadline
                            )
                            val statusDesc = when {
                                !permissions.anyOverlayReady ->
                                    if (isFa) "نیازمند فعال‌سازی موتور سوپر یا مجوز شناور" else "Enable Super Engine or Overlay permission"
                                settings.temporarilyHidden ->
                                    if (isFa) "به‌صورت موقت مخفی شده" else "Temporarily hidden"
                                settings.islandEnabled && health.activeOverlayEngine == "W1_SUPER" ->
                                    if (isFa) "پنجره دسترس‌پذیری متصل است"
                                    else "Accessibility window attached"
                                settings.islandEnabled && health.activeOverlayEngine == "W2_SAFE" ->
                                    if (isFa) "حالت پشتیبان فعال است • زیر نوار وضعیت"
                                    else "Fallback active • below status bar"
                                settings.islandEnabled && permissions.accessibilityOverlayEnabled && !permissions.accessibilityOverlayConnected ->
                                    if (isFa) "دسترسی روشن است، ولی سرویس متصل نیست"
                                    else "Accessibility enabled, but service disconnected"
                                settings.islandEnabled && permissions.accessibilityOverlayConnected ->
                                    if (isFa) "سرویس متصل است؛ پنجره هنوز آماده نیست"
                                    else "Service connected; window not attached yet"
                                settings.islandEnabled ->
                                    if (isFa) "موتور ایمن W2 آماده اجرا" else "W2 Safe Engine standing by"
                                else ->
                                    if (isFa) "غیرفعال" else "Paused"
                            }
                            DynovaText(
                                text = statusDesc,
                                style = DynovaTheme.typography.label,
                                color = colors.textSecondary
                            )
                        }
                        DynovaToggle(
                            checked = settings.islandEnabled && permissions.anyOverlayReady,
                            onCheckedChange = onToggleMaster
                        )
                    }

                    // 1-tap Super Status-Bar Engine (W1) upgrade banner whenever W1 isn't enabled yet
                    if ((!permissions.accessibilityOverlayConnected ||
                        settings.overlayEngineMode == OverlayEngineMode.FLOATING_SAFE ||
                        settings.statusBarPlacement == com.dynova.domain.model.StatusBarPlacement.BELOW_STATUS_BAR) && settings.islandEnabled) {
                        Spacer(Modifier.height(DynovaSpacing.Space16))
                        DynovaDivider()
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        DynovaText(
                            text = if (isFa) {
                                "برای تنظیم جایگاه و بررسی اتصال واقعی سرویس، بخش دسترسی‌ها را باز کنید."
                            } else {
                                "Open Permissions to adjust placement and check the actual service connection."
                            },
                            style = DynovaTheme.typography.caption,
                            color = colors.textSecondary
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        GlassButton(
                            text = if (isFa) "بررسی جایگاه و اتصال" else "Check placement & connection",
                            icon = DynovaIcons.Sparkle,
                            primary = true,
                            onClick = { onNavigate(DynovaScreen.PERMISSIONS) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (settings.temporarilyHidden) {
                        Spacer(Modifier.height(DynovaSpacing.Space16))
                        GlassButton(
                            text = if (isFa) "نمایش مجدد کپسول" else "Show Capsule Now",
                            icon = DynovaIcons.Eye,
                            primary = true,
                            onClick = coord::restoreHiddenIsland,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!permissions.coreReady) {
                        Spacer(Modifier.height(DynovaSpacing.Space16))
                        DynovaDivider()
                        Spacer(Modifier.height(DynovaSpacing.Space16))
                        DynovaText(
                            text = if (isFa) {
                                "برای نمایش شناور و تشخیص واقعی موسیقی و اعلان‌ها، دسترسی‌های زیر را فعال کنید:"
                            } else {
                                "Enable official system permissions for floating capsule, music & notifications:"
                            },
                            style = DynovaTheme.typography.label,
                            color = colors.textSecondary
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                        ) {
                            if (!permissions.anyOverlayReady) {
                                GlassButton(
                                    text = if (isFa) "مجوز شناور" else "Overlay",
                                    icon = DynovaIcons.Island,
                                    primary = true,
                                    onClick = onOpenOverlaySettings,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (!permissions.notificationListenerEnabled) {
                                GlassButton(
                                    text = if (isFa) "موسیقی و اعلان" else "Media & Alerts",
                                    icon = DynovaIcons.MusicNote,
                                    primary = permissions.overlayGranted,
                                    onClick = onOpenListenerSettings,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Stagger 2: Display Tabular Telemetry Grid (Real counters only)
        item(key = "quick_categories") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (isFa) "دسترسی سریع" else "QUICK ACCESS")
                GlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                            GlassButton(text = if (isFa) "موسیقی" else "Music", icon = DynovaIcons.MusicNote,
                                onClick = { onNavigate(DynovaScreen.MUSIC) }, modifier = Modifier.weight(1f))
                            GlassButton(text = if (isFa) "اعلان‌ها" else "Alerts", icon = DynovaIcons.Bell,
                                onClick = { onNavigate(DynovaScreen.NOTIFICATIONS) }, modifier = Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                            GlassButton(text = if (isFa) "ظاهر" else "Appearance", icon = DynovaIcons.Appearance,
                                onClick = { onNavigate(DynovaScreen.APPEARANCE) }, modifier = Modifier.weight(1f))
                            GlassButton(text = if (isFa) "فعالیت‌ها" else "Activities", icon = DynovaIcons.Layers,
                                onClick = { onNavigate(DynovaScreen.ACTIVITIES) }, modifier = Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                            GlassButton(text = if (isFa) "تنظیمات" else "Settings", icon = DynovaIcons.Sliders,
                                onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) }, modifier = Modifier.weight(1f))
                            GlassButton(text = if (isFa) "دسترسی‌ها" else "Permissions", icon = DynovaIcons.Shield,
                                onClick = { onNavigate(DynovaScreen.PERMISSIONS) }, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item(key = "stats_grid") {
            StaggeredEntrance(index = 2) {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                    ) {
                        StatDisplayCard(
                            value = stats.activitiesCount.toString(),
                            label = if (isFa) "فعالیت‌های امروز" else "TODAY EVENTS",
                            modifier = Modifier.weight(1f)
                        )
                        StatDisplayCard(
                            value = stats.notificationsReceived.toString(),
                            label = if (isFa) "اعلان‌های دریافتی" else "NOTIFICATIONS",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                    ) {
                        StatDisplayCard(
                            value = stats.tracksPlayed.toString(),
                            label = if (isFa) "آهنگ‌های پخش‌شده" else "TRACKS PLAYED",
                            modifier = Modifier.weight(1f)
                        )
                        StatDisplayCard(
                            value = battery?.let { "${it.percentage}%" } ?: "--",
                            label = if (isFa) "شارژ باتری" else "BATTERY LEVEL",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Stagger 3: Studio Modules Navigation (Customization, Permissions, Diagnostics)
        item(key = "studio_modules") {
            StaggeredEntrance(index = 3) {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(
                        title = if (isFa) "کنترل و مهندسی سیستم" else "SYSTEM STUDIO"
                    )
                    GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space8)) {
                        DynovaSettingRow(
                            icon = DynovaIcons.Sliders,
                            title = if (isFa) "شخصی‌سازی کپسول و ژست‌ها" else "Capsule Customization & Gestures",
                            subtitle = if (isFa) "اندازه، موقعیت بریدگی دوربین، حساسیت و حرکات سفارشی" else "Size, camera cutout offset, haptics & custom gestures",
                            onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) },
                            trailing = {
                                DynovaIcon(
                                    imageVector = if (isFa) DynovaIcons.ChevronLeft else DynovaIcons.ChevronRight,
                                    contentDescription = null,
                                    size = DynovaSpacing.IconSizeSmall,
                                    tint = colors.iconInactive
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Shield,
                            title = if (isFa) "مدیریت دسترسی‌ها" else "Permissions & Compatibility",
                            subtitle = if (permissions.coreReady) {
                                if (isFa) "تمام دسترسی‌های اصلی فعال هستند" else "All core permissions active"
                            } else {
                                if (isFa) "بررسی و تکمیل دسترسی‌های سیستمی" else "Review required Android permissions"
                            },
                            active = permissions.coreReady,
                            onClick = { onNavigate(DynovaScreen.PERMISSIONS) },
                            trailing = {
                                DynovaIcon(
                                    imageVector = if (permissions.coreReady) DynovaIcons.Check else DynovaIcons.Warning,
                                    contentDescription = null,
                                    size = DynovaSpacing.IconSizeSmall,
                                    tint = colors.iconActive
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Diagnostics,
                            title = if (isFa) "عیب‌یابی و وضعیت سرویس‌ها" else "Diagnostics & Service Health",
                            subtitle = if (isFa) {
                                "نشست‌های موسیقی: ${health.activeMediaSessionCount} • گزارش زنده رویدادها"
                            } else {
                                "Active media sessions: ${health.activeMediaSessionCount} • Live engine log"
                            },
                            onClick = { onNavigate(DynovaScreen.DIAGNOSTICS) },
                            trailing = {
                                DynovaIcon(
                                    imageVector = if (isFa) DynovaIcons.ChevronLeft else DynovaIcons.ChevronRight,
                                    contentDescription = null,
                                    size = DynovaSpacing.IconSizeSmall,
                                    tint = colors.iconInactive
                                )
                            }
                        )
                    }
                }
            }
        }

        // Stagger 4: Quick Test Mode Sandbox
        item(key = "test_sandbox") {
            val cinemaRunning by coord.isCinemaRunning.collectAsState()
            StaggeredEntrance(index = 4) {
                TestModePanelCard(
                    activeScenario = activeTest,
                    isCinemaRunning = cinemaRunning,
                    onToggleCinema = coord::toggleCinemaShowcase,
                    onSelect = coord::startTestScenario,
                    onStop = coord::stopTestMode,
                    isFa = isFa
                )
            }
        }
    }
}

@Composable
private fun StatDisplayCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = DynovaTheme.colors
    GlassCard(
        modifier = modifier,
        contentPadding = PaddingValues(DynovaSpacing.CardPadding)
    ) {
        DynovaText(
            text = value,
            style = DynovaTheme.typography.displayCompact,
            color = colors.textHighlight,
            maxLines = 1
        )
        Spacer(Modifier.height(DynovaSpacing.Space8))
        DynovaText(
            text = label,
            style = DynovaTheme.typography.caption,
            color = colors.textSecondary,
            maxLines = 1
        )
    }
}

@Composable
internal fun TestModePanelCard(
    activeScenario: TestScenario?,
    onSelect: (TestScenario) -> Unit,
    onStop: () -> Unit,
    isFa: Boolean,
    isCinemaRunning: Boolean = false,
    onToggleCinema: (() -> Unit)? = null
) {
    val colors = DynovaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
        DynovaSectionHeader(
            title = if (isFa) "آزمایشگاه سناریوهای نمونه (۱۱ حالت شبیه‌سازی)" else "SAMPLE SCENARIO LAB (11 SIMULATED MODES)",
            trailingText = if (activeScenario != null || isCinemaRunning) {
                if (isFa) "توقف تست" else "STOP"
            } else null,
            onTrailingClick = if (activeScenario != null || isCinemaRunning) onStop else null
        )
        GlassCard {
            DynovaText(
                text = if (isFa) {
                    "همهٔ سناریوهای این بخش شبیه‌سازی‌شده و نمونه هستند، نه تماس، شارژ یا اعلان واقعی. برخی اقدام‌های عمومی مانند چراغ‌قوه یا حالت فیلم همچنان تنظیمات واقعی را تغییر می‌دهند."
                } else {
                    "All scenarios here are simulated samples, not real calls, charging or notifications. General actions such as flashlight or movie mode still change real settings."
                },
                style = DynovaTheme.typography.label,
                color = colors.textSecondary
            )
            if (onToggleCinema != null) {
                Spacer(Modifier.height(DynovaSpacing.Space12))
                GlassButton(
                    text = if (isCinemaRunning) {
                        if (isFa) "توقف نمایش سینمایی خودکار" else "Stop Auto Cinema Showcase"
                    } else {
                        if (isFa) "پخش دموی سینمایی خودکار (رقص نور + پیام + تماس)" else "Play Auto Cinema Showcase (8 Live Acts)"
                    },
                    icon = if (isCinemaRunning) DynovaIcons.Close else DynovaIcons.Aurora,
                    primary = !isCinemaRunning,
                    onClick = onToggleCinema,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(DynovaSpacing.Space16))
            val row1 = listOf(
                TestScenario.MUSIC to (if (isFa) "رقص نور موزیک" else "Concert Music"),
                TestScenario.NOTIFICATION to (if (isFa) "پیام و پاسخ" else "Smart Reply"),
                TestScenario.OTP_SMS to (if (isFa) "رمز پویا" else "OTP Code")
            )
            val row2 = listOf(
                TestScenario.VOLUME_HUD to (if (isFa) "ولوم زنده" else "Volume HUD"),
                TestScenario.FOCUS_DND to (if (isFa) "مزاحم نشوید" else "Focus DND"),
                TestScenario.INCOMING_CALL to (if (isFa) "تماس ورودی" else "Call")
            )
            val row3 = listOf(
                TestScenario.CHARGING to (if (isFa) "شارژ ۴۵W" else "45W Charge"),
                TestScenario.TIMER to (if (isFa) "تایمر حلقه‌ای" else "Timer Ring"),
                TestScenario.HEADPHONES to (if (isFa) "ایرپاد پرو" else "AirPods")
            )
            val row4 = listOf(
                TestScenario.RINGER_SILENT to (if (isFa) "حالت بی‌صدا" else "Silent"),
                TestScenario.MULTI_ISLAND to (if (isFa) "جزیره دوقلو مایع" else "Liquid Split")
            )
            listOf(row1, row2, row3, row4).forEachIndexed { rIdx, rowItems ->
                if (rIdx > 0) Spacer(Modifier.height(DynovaSpacing.Space8))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                ) {
                    rowItems.forEach { (sc, label) ->
                        GlassChip(
                            label = label,
                            selected = activeScenario == sc,
                            onClick = { if (activeScenario == sc) onStop() else onSelect(sc) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. APPEARANCE SCREEN (3 Live Themes + Adaptive Glass + Motion + Language)
// ============================================================================

@Composable
internal fun AppearanceScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp,
    onBack: () -> Unit
) {
    val repo = deps.coordinator.settingsRepository
    val settings by repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val isFa = DynovaTheme.isPersian

    DynovaPageColumn(
        title = if (isFa) "ظاهر و شیشه مایع" else "Appearance & Liquid Glass",
        subtitle = if (isFa) "تم‌های هماهنگ و تنظیم نور شیشه" else "Coordinated themes and glass lighting",
        bottomInset = bottomInset,
        onBack = onBack
    ) {
        // Live 3-Theme Selector
        item(key = "themes") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "تم‌های اختصاصی DYNOVA" else "SIGNATURE THEMES")
                GlassCard {
                    ThemePreviewCard(
                        mode = DynovaThemeMode.NOIR_GLASS,
                        title = "NOIR GLASS",
                        subtitle = if (isFa) "مشکی لطیف، شیشهٔ ظریف و پس‌زمینهٔ محافظ برای جزیره" else "Soft black glass with an opaque island backdrop",
                        selected = settings.themeMode == DynovaThemeMode.NOIR_GLASS,
                        onClick = { scope.launch { repo.update { it.copy(themeMode = DynovaThemeMode.NOIR_GLASS) } } }
                    )
                    ThemePreviewCard(
                        mode = DynovaThemeMode.OBSIDIAN_CHROME,
                        title = "OBSIDIAN CHROME",
                        subtitle = if (isFa) "مشکی ابسیدین، شیشه دودی، لبه کرومی و درخشش نقره‌ای" else "Deep black obsidian, smoked glass & specular chrome rim",
                        selected = settings.themeMode == DynovaThemeMode.OBSIDIAN_CHROME,
                        onClick = { scope.launch { repo.update { it.copy(themeMode = DynovaThemeMode.OBSIDIAN_CHROME) } } }
                    )
                    ThemePreviewCard(
                        mode = DynovaThemeMode.CRYSTAL_WHITE,
                        title = "CRYSTAL WHITE",
                        subtitle = if (isFa) "شیشه کریستالی روشن، سفید صدفی، انعکاس نقره‌ای و تایپوگرافی مشکی" else "Luminous pearl crystal, silver edge contour & obsidian ink",
                        selected = settings.themeMode == DynovaThemeMode.CRYSTAL_WHITE,
                        onClick = { scope.launch { repo.update { it.copy(themeMode = DynovaThemeMode.CRYSTAL_WHITE) } } }
                    )
                    ThemePreviewCard(
                        mode = DynovaThemeMode.PRISMATIC_MONO,
                        title = "PRISMATIC MONO",
                        subtitle = if (isFa) "شکست نور منشوری سفید و نقره‌ای چندتوقف بدون هیچ رنگ اشباع" else "Multi-stop achromatic light dispersion across carbon glass",
                        selected = settings.themeMode == DynovaThemeMode.PRISMATIC_MONO,
                        onClick = { scope.launch { repo.update { it.copy(themeMode = DynovaThemeMode.PRISMATIC_MONO) } } }
                    )
                }
            }
        }

        // Language & Typography Direction
        item(key = "language") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "زبان و تایپوگرافی (Estedad / Sora)" else "LANGUAGE & TYPOGRAPHY")
                GlassCard {
                    val langs = listOf(AppLanguage.PERSIAN, AppLanguage.ENGLISH, AppLanguage.SYSTEM)
                    DynovaSegmentedControl(
                        options = listOf("فارسی (RTL)", "English", if (isFa) "سیستم" else "System"),
                        selectedIndex = langs.indexOf(settings.language).coerceAtLeast(0),
                        onSelect = { idx ->
                            scope.launch { repo.update { it.copy(language = langs[idx]) } }
                        }
                    )
                }
            }
        }

        // Adaptive Glass Controls
        item(key = "adaptive_glass") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "متریال شیشه تطبیقی (Adaptive Glass)" else "ADAPTIVE GLASS RECIPE")
                GlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)) {
                        DynovaSlider(
                            icon = DynovaIcons.Appearance,
                            title = if (isFa) "تراکم لایه پایه (Opacity)" else "Base Layer Opacity",
                            subtitle = if (isFa) "برای پنل‌های برنامه؛ بدنهٔ جزیره برای خوانایی پایهٔ مات دارد" else "For in-app surfaces; the island keeps an opaque readability shield",
                            valueText = "${(settings.glassOpacity * 100).roundToInt()}%",
                            value = settings.glassOpacity,
                            valueRange = 0.85f..0.98f,
                            onValueChange = { v -> scope.launch { repo.update { it.copy(glassOpacity = v) } } }
                        )
                        DynovaDivider()
                        DynovaSlider(
                            icon = DynovaIcons.Sparkle,
                            title = if (isFa) "بلور پس‌زمینه پنل‌های درون‌برنامه" else "In-App Sheet Backdrop Blur",
                            subtitle = if (isFa) "فقط برای پنل‌های داخلی در Android 12+ (صفحه گوشی هرگز تار نمی‌شود)" else "Android 12+ in-app sheet depth only (never blurs your phone screen)",
                            valueText = "${settings.glassBlurRadiusDp.roundToInt()} dp",
                            value = settings.glassBlurRadiusDp,
                            valueRange = 0f..48f,
                            onValueChange = { v -> scope.launch { repo.update { it.copy(glassBlurRadiusDp = v) } } }
                        )
                        DynovaDivider()
                        DynovaSlider(
                            icon = DynovaIcons.Eye,
                            title = if (isFa) "درخشش لبه بالایی (Specular)" else "Top Specular Highlight",
                            valueText = "${(settings.specularIntensity * 100).roundToInt()}%",
                            value = settings.specularIntensity,
                            valueRange = 0.20f..0.42f,
                            onValueChange = { v -> scope.launch { repo.update { it.copy(specularIntensity = v) } } }
                        )
                        DynovaDivider()
                        DynovaSlider(
                            icon = DynovaIcons.Grid,
                            title = if (isFa) "بافت دانه شیشه (Monochrome Grain)" else "Surface Micro-Grain",
                            valueText = String.format(Locale.US, "%.1f%%", settings.grainIntensity * 100f),
                            value = settings.grainIntensity,
                            valueRange = 0f..0.045f,
                            onValueChange = { v -> scope.launch { repo.update { it.copy(grainIntensity = v) } } }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Sliders,
                            title = if (isFa) "بهینه‌سازی خودکار شیشه" else "Smart Hardware Scaling",
                            subtitle = if (isFa) "تنظیم ملایم شدت بلور روی دستگاه‌های کم‌مصرف" else "Gracefully tunes glass intensity on low-RAM hardware",
                            active = settings.adaptiveGlassAutoScale,
                            trailing = {
                                DynovaToggle(
                                    checked = settings.adaptiveGlassAutoScale,
                                    onCheckedChange = { c -> scope.launch { repo.update { it.copy(adaptiveGlassAutoScale = c) } } }
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Island,
                            title = if (isFa) "مشکی مطلق AMOLED (#000000)" else "Pure AMOLED #000000 Fusion",
                            subtitle = if (isFa) "محو شدن ۱۰۰٪ حفره دوربین سلفی درون کپسول فشرده" else "Zero-nit compact core vanishes the physical camera punch-hole",
                            active = settings.pureOledBlackCapsule,
                            trailing = {
                                DynovaToggle(
                                    checked = settings.pureOledBlackCapsule,
                                    onCheckedChange = { c -> scope.launch { repo.update { it.copy(pureOledBlackCapsule = c) } } }
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Aurora,
                            title = if (isFa) "شیدر اپتیکال AGSL و قطره مایع" else "AGSL Liquid Lens & Metaball GPU",
                            subtitle = if (isFa) "انکسار لبه Fresnel و پیوند مایع کپسول دوقلو (اندروید ۱۳+)" else "Hardware SDF Fresnel refraction & liquid droplet merge (Android 13+)",
                            active = settings.agslLiquidShaderEnabled,
                            trailing = {
                                DynovaToggle(
                                    checked = settings.agslLiquidShaderEnabled,
                                    onCheckedChange = { c -> scope.launch { repo.update { it.copy(agslLiquidShaderEnabled = c) } } }
                                )
                            }
                        )
                    }
                }
            }
        }

        // Motion & Atmosphere Controls
        item(key = "motion") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "فیزیک حرکت و نورپردازی" else "MOTION PHYSICS & LIGHTING")
                GlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                        DynovaText(
                            text = if (isFa) "سرعت انیمیشن‌ها" else "Animation Response",
                            style = DynovaTheme.typography.body,
                            color = DynovaTheme.colors.textHeadline
                        )
                        val speeds = listOf(
                            AnimationSpeedPreset.SNAPPY,
                            AnimationSpeedPreset.BALANCED,
                            AnimationSpeedPreset.CINEMATIC
                        )
                        DynovaSegmentedControl(
                            options = if (isFa) listOf("سریع", "متعادل", "سینمایی") else listOf("Snappy", "Balanced", "Cinematic"),
                            selectedIndex = speeds.indexOf(settings.animationSpeed).coerceAtLeast(0),
                            onSelect = { i -> scope.launch { repo.update { it.copy(animationSpeed = speeds[i]) } } }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Sparkle,
                            title = if (isFa) "انعکاس نور محیطی (Light Sweep)" else "Cinematic Light Sweep",
                            subtitle = if (isFa) "حرکت بسیار ظریف نور روی سطوح شیشه‌ای" else "Slow ambient light reflection across primary glass",
                            active = settings.ambientLightSweep,
                            trailing = {
                                DynovaToggle(
                                    checked = settings.ambientLightSweep,
                                    onCheckedChange = { c -> scope.launch { repo.update { it.copy(ambientLightSweep = c) } } }
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Bolt,
                            title = if (isFa) "درخشش لبه (Edge Glow)" else "Monochrome Edge Glow",
                            subtitle = if (isFa) "هاله نوری مونوکروم هنگام رویدادهای مهم" else "Subtle white edge pulse on priority transitions",
                            active = settings.edgeGlowEnabled,
                            trailing = {
                                DynovaToggle(
                                    checked = settings.edgeGlowEnabled,
                                    onCheckedChange = { c -> scope.launch { repo.update { it.copy(edgeGlowEnabled = c) } } }
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Battery,
                            title = if (isFa) "حالت ذخیره باتری (Battery Saver)" else "Battery Saver Mode",
                            subtitle = if (isFa) "توقف انیمیشن‌های محیطی با حفظ نرمی تعاملات" else "Disables ambient effects while keeping spring interactions",
                            active = settings.batterySaverMode,
                            trailing = {
                                DynovaToggle(
                                    checked = settings.batterySaverMode,
                                    onCheckedChange = { c -> scope.launch { repo.update { it.copy(batterySaverMode = c) } } }
                                )
                            }
                        )
                    }
                }
            }
        }

        // 100% Offline Studio Preset Backup & Restore (v5.0 — Zero Internet, Zero Storage Permissions!)
        item(key = "offline_preset_backup") {
            val ctx = LocalContext.current
            val colors = DynovaTheme.colors
            var backupStatus by remember { mutableStateOf<String?>(null) }
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(
                    title = if (isFa) "پشتیبان‌گیری آفلاین پروفایل (JSON)" else "OFFLINE STUDIO PRESET BACKUP"
                )
                GlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                        DynovaText(
                            text = if (isFa) {
                                "بخشی از تنظیمات ظاهر و جزیره از طریق کلیپ‌بورد صادر می‌شود؛ این فایل پشتیبان کامل تنظیمات یا تاریخچه نیست."
                            } else {
                                "Export selected appearance and island settings to the clipboard. This is not a full backup of settings or history."
                            },
                            style = DynovaTheme.typography.caption,
                            color = colors.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                        ) {
                            GlassButton(
                                text = if (isFa) "کپی پروفایل" else "Export Preset",
                                icon = DynovaIcons.Upload,
                                onClick = {
                                    val json = repo.exportPresetJson()
                                    val ok = IntentLauncherHelper.copyPlainTextToClipboard(
                                        ctx,
                                        label = "DYNOVA v5 Preset",
                                        text = json
                                    )
                                    backupStatus = if (ok) {
                                        if (isFa) "پروفایل تنظیمات در کلیپ‌بورد کپی شد ✓" else "Studio preset copied to clipboard ✓"
                                    } else {
                                        if (isFa) "خطا در دسترسی به کلیپ‌بورد" else "Could not copy to clipboard"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            GlassButton(
                                text = if (isFa) "بازیابی" else "Restore Preset",
                                icon = DynovaIcons.Download,
                                onClick = {
                                    scope.launch {
                                        val raw = IntentLauncherHelper.readPlainTextFromClipboard(ctx).orEmpty()
                                        val restored = repo.importPresetJson(raw)
                                        backupStatus = if (restored) {
                                            if (isFa) "پروفایل با موفقیت بازیابی و اعمال شد ✓" else "Studio preset restored & applied ✓"
                                        } else {
                                            if (isFa) "پروفایل معتبر DYNOVA در کلیپ‌بورد یافت نشد" else "No valid DYNOVA preset JSON found in clipboard"
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!backupStatus.isNullOrBlank()) {
                            DynovaText(
                                text = backupStatus.orEmpty(),
                                style = DynovaTheme.typography.caption,
                                color = colors.textHeadline
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewCard(
    mode: DynovaThemeMode,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = DynovaColorSchemes.forMode(mode)
    val colors = DynovaTheme.colors
    val accent = DynovaPreviewAccents.Music
    val rowShape = RoundedCornerShape(15.dp)
    Row(
        modifier = Modifier.fillMaxWidth()
            .semantics { this.selected = selected }
            .dynovaPressable(onClick = onClick)
            .clip(rowShape)
            .background(if (selected) accent.copy(alpha = if (colors.isLight) .07f else .09f) else Color.Transparent)
            .border(DynovaSpacing.GlassBorderWidth,
                if (selected) accent.copy(alpha = .34f) else Color.Transparent, rowShape)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
    ) {
        Box(
            modifier = Modifier.size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(scheme.surfaceElevated, scheme.surfaceBase, scheme.background)))
                .border(DynovaSpacing.SpecularLineThickness,
                    colors.borderStrong.copy(alpha = if (selected) .5f else .26f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.width(24.dp).height(9.dp).clip(CircleShape).background(scheme.capsuleBase)
                .border(DynovaSpacing.SpecularLineThickness, scheme.borderStrong.copy(alpha = .35f), CircleShape),
                contentAlignment = Alignment.Center) {
                Box(Modifier.width(9.dp).height(3.dp).clip(CircleShape).background(accent.copy(alpha = .85f)))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
            DynovaText(title, style = DynovaTheme.typography.body, color = colors.textHeadline, maxLines = 1)
            DynovaText(subtitle, style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 3)
        }
        Box(Modifier.size(22.dp).clip(CircleShape)
            .background(if (selected) accent else Color.Transparent)
            .border(DynovaSpacing.GlassBorderWidth, if (selected) accent else colors.borderStrong.copy(alpha = .2f), CircleShape),
            contentAlignment = Alignment.Center) {
            if (selected) DynovaIcon(DynovaIcons.Check, contentDescription = null, size = 12.dp, tint = DynovaPalette.AbsoluteBlack)
        }
    }
}

// ============================================================================
// 3. MUSIC SCREEN (DYNOVA Music Engine Studio + Sessions + Preferred Player)
// ============================================================================

@Composable
internal fun MusicSettingsScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp,
    onBack: () -> Unit,
    onOpenListenerSettings: () -> Unit
) {
    val coord = deps.coordinator
    val repo = coord.settingsRepository
    val settings by repo.settings.collectAsState()
    val music by coord.mediaEngine.activeMusic.collectAsState()
    val musicLoop by coord.musicLoop.collectAsState()
    var loopFeedback by remember { mutableStateOf<String?>(null) }
    val sessions by coord.mediaEngine.allSessions.collectAsState()
    val permissions by deps.permissionRepository.permissions.collectAsState()
    val installedApps by deps.installedAppsRepository.installedApps.collectAsState()
    val screenOn by coord.batteryMonitor.isScreenInteractive.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian

    var showPlayerSheet by remember { mutableStateOf(false) }
    var loadingApps by remember { mutableStateOf(false) }
    BackHandler(enabled = showPlayerSheet) { showPlayerSheet = false }

    LaunchedEffect(Unit) {
        loadingApps = true
        deps.installedAppsRepository.loadIfNeeded()
        loadingApps = false
    }

    // Live playback position for the duet dance clock. 250 ms is enough to land on a bar downbeat
    // (the preview's window is 45% of a beat) without a per-frame recomposition of the page.
    var musicPosMs by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(music?.trackSignature, music?.isPlaying, screenOn) {
        val m = music
        if (m == null || !m.isPlaying || !screenOn) {
            musicPosMs = -1L
        } else {
            while (isActive) {
                musicPosMs = PlaybackPositionCalculator.compute(m, coord.clock.elapsedRealtime()).currentPositionMs
                kotlinx.coroutines.delay(250L)
            }
        }
    }

    Box {
        DynovaPageColumn(
            title = if (isFa) "موتور موسیقی DYNOVA" else "DYNOVA Music Engine",
            subtitle = if (isFa) "کنترل دقیق MediaSession، مدیریت چند پلیر و زمان‌سنجی همگام" else "Precision MediaSession control & multi-player intelligence",
            bottomInset = bottomInset,
            onBack = onBack,
            trailingHeader = {
                GlassIconBubble(
                    icon = DynovaIcons.Refresh,
                    modifier = Modifier.dynovaPressable { coord.mediaEngine.refreshSessions() }
                )
            }
        ) {
            if (!permissions.notificationListenerEnabled) {
                item(key = "music_perm_warn") {
                    DynovaEmptyState(
                        icon = DynovaIcons.Shield,
                        title = if (isFa) "دسترسی نشست موسیقی مورد نیاز است" else "MediaSession Access Required",
                        description = if (isFa) {
                            "اندروید برای شناسایی قانونی Spotify، YouTube Music و سایر پلیرها به دسترسی Notification Listener نیاز دارد."
                        } else {
                            "Android requires Notification Listener access to read active MediaSessions from Spotify, YouTube Music, and local players."
                        },
                        actionLabel = if (isFa) "بازکردن تنظیمات دسترسی" else "Grant Official Access",
                        onAction = onOpenListenerSettings
                    )
                }
            }

            item(key = "music_signal_monitor") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    MusicSignalMonitor(
                        music = music,
                        settings = settings,
                        artworkCache = coord.artworkCache,
                        isFa = isFa)
                    // Journey label + library state (preview: DistillSettingsSection header area).
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                            Box(Modifier.size(6.dp).clip(CircleShape)
                                .background(DynovaIslandSignals.Ice.copy(alpha = 0.8f)))
                            DynovaText(if (isFa) "مسیر بخش‌های تراک" else "Track section journey",
                                style = DynovaTheme.typography.label, color = colors.textHeadline, maxLines = 1)
                        }
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        DynovaText(if (isFa) "کتابخانه‌ای برای مسیر پیدا نشد" else "No journey library found",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    }
                }
            }

            item(key = "music_pixel_companion") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                // Section name and framing follow the preview (CompanionSettingsSection).
                DynovaSectionHeader(title = if (isFa) "همراه صحنه و دی‌جی پیکسلی" else "STAGE COMPANION & PIXEL DJ")
                GlassCard {
                    DynovaText(
                        if (isFa) "متخصص موسیقی: فقط در بال کپسول موسیقی و صحنهٔ پنل موزیک حضور دارد؛ هیچ دخالتی در تماس، اعلان، تایمر یا شارژ ندارد."
                            else "Music specialist: appears only in the music capsule wing and the music panel stage; never touches call, notification, timer or charging.",
                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    DynovaText(if (isFa) "نمایش همراه در جزیرهٔ موسیقی" else "Show companion in the music island",
                        style = DynovaTheme.typography.title, color = colors.textHeadline)
                    DynovaText(if (isFa) "صحنهٔ تمام‌قد در پنل + سر و گوش‌های متحرک در کپسول"
                        else "Full-body stage in the panel, animated head and ears in the capsule",
                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    Spacer(Modifier.height(8.dp))
                    DynovaSettingRow(icon = DynovaIcons.Appearance,
                        title = if (isFa) "همراه در جزیره" else "Companion in the island",
                        active = settings.companionEnabled,
                        trailing = { DynovaToggle(settings.companionEnabled, { enabled ->
                            scope.launch { repo.update { it.copy(companionEnabled = enabled) } }
                        }) })
                    if (settings.companionEnabled) {
                        // The stage plus its toolbar, matching the preview's MusicCompanionSection:
                        // 204dp stage, then a 28dp toolbar holding the synth toggle, the three wing
                        // chips and the hide control. The chips were previously three generic
                        // segmented options below the stage with no relation to where they apply.
                        PixelCompanionStage(
                            playing = music?.isPlaying == true,
                            screenOn = screenOn,
                            batterySaver = settings.batterySaverMode,
                            // Preview: 204dp with the duet on, 182dp solo.
                            height = if (settings.shigureDuetEnabled) 204.dp else 182.dp,
                            stageFx = settings.companionStageFx,
                            intensity = settings.companionIntensity,
                            accent = music?.accentColorArgb?.let { Color(it) } ?: com.dynova.designsystem.DynovaStudioPalette.StudioPink,
                            secondaryAccent = music?.secondaryAccentArgb?.let { Color(it) } ?: com.dynova.designsystem.DynovaStudioPalette.StudioViolet,
                            tertiaryAccent = music?.tertiaryAccentArgb?.let { Color(it) } ?: com.dynova.designsystem.DynovaStudioPalette.ElectricCyan,
                            bpm = music?.bpm ?: 0,
                            sectionLabel = if (isFa) "استراحت" else "REST",
                            phraseLabel = "AABA",
                            duetOn = settings.shigureDuetEnabled,
                            positionMs = musicPosMs.takeIf { it >= 0L },
                            onToggleDuet = { on -> scope.launch { repo.update { it.copy(shigureDuetEnabled = on) } } }
                        )
                        Spacer(Modifier.height(6.dp))
                        CompanionStageToolbar(
                            settings = settings,
                            isFa = isFa,
                            onWingMode = { mode -> scope.launch { repo.update { it.copy(capsuleWingMode = mode) } } },
                            onToggleStageFx = { on -> scope.launch { repo.update { it.copy(companionStageFx = on) } } }
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    MusicDuetToggle(
                        enabled = settings.shigureDuetEnabled,
                        onToggle = { on -> scope.launch { repo.update { it.copy(shigureDuetEnabled = on) } } },
                        isFa = isFa)
                    SettingsSynthToggle(
                        enabled = false,
                        onToggle = { },
                        isFa = isFa)
                    DynovaSettingRow(icon = DynovaIcons.Headphones,
                        title = if (isFa) "هدست میکروفنِ صحنه" else "Stage mic headset",
                        subtitle = if (isFa) "هم‌رنگ با پالت آلبوم جاری" else "Tinted with the current album palette",
                        active = settings.companionHeadsetEnabled,
                        trailing = { DynovaToggle(settings.companionHeadsetEnabled, { enabled ->
                            scope.launch { repo.update { it.copy(companionHeadsetEnabled = enabled) } }
                        }) })
                    DynovaSettingRow(icon = DynovaIcons.Sparkle,
                        title = if (isFa) "درخشش ضربان‌دار (گیره‌سر و گوشواره)" else "Pulse glow (hairpin & earrings)",
                        active = settings.companionBeatGlowEnabled,
                        trailing = { DynovaToggle(settings.companionBeatGlowEnabled, { enabled ->
                            scope.launch { repo.update { it.copy(companionBeatGlowEnabled = enabled) } }
                        }) })
                    DynovaSettingRow(icon = DynovaIcons.Aurora,
                        title = if (isFa) "نور صحنه و ذرات باس" else "Stage lighting and bass particles",
                        active = settings.companionStageFx,
                        trailing = { DynovaToggle(settings.companionStageFx, { enabled ->
                            scope.launch { repo.update { it.copy(companionStageFx = enabled) } }
                        }) })
                    DynovaText(if (isFa) "بال سمت چپِ کپسول موسیقی (پنل باز)" else "Music panel wing mode",
                        style = DynovaTheme.typography.label, color = colors.textHeadline)
                    Spacer(Modifier.height(8.dp))
                    DynovaSegmentedControl(options = if (isFa) listOf("همراه", "اکولایزر", "کاور") else listOf("Companion", "Equalizer", "Artwork"),
                        selectedIndex = settings.musicWingMode.coerceIn(0, 2),
                        onSelect = { index -> scope.launch { repo.update { it.copy(musicWingMode = index) } } })
                    Spacer(Modifier.height(8.dp))
                    DynovaSlider(title = if (isFa) "شدت رقص" else "Dance intensity",
                        value = settings.companionIntensity, valueRange = .4f..1.4f,
                        valueText = "${(settings.companionIntensity * 100).roundToInt()}%",
                        onValueChange = { value -> scope.launch { repo.update { it.copy(companionIntensity = value) } } })
                    Spacer(Modifier.height(8.dp))
                    DynovaText(if (isFa) "حرکت تزئینی با وضعیت پخش فعال می‌شود و تحلیل ضرب صدا نیست." else "Decorative motion follows playback state; it does not analyze the beat.",
                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    DynovaSettingRow(icon = DynovaIcons.MusicNote,
                        title = if (isFa) "هم‌رقصی Shigure Ui کنار لونا" else "Shigure Ui duet beside Luna",
                        subtitle = if (isFa) "هم‌تیمیِ کوچک‌تر در چپِ لونا با رنگ‌های لطیف و لبه‌های تیز · نور و سایهٔ مشترک در وسط · اورجینال ۱×"
                            else "Smaller teammate left of Luna · shared light & shadow · 1× original",
                        active = settings.shigureDuetEnabled,
                        trailing = { DynovaToggle(settings.shigureDuetEnabled, { enabled ->
                            scope.launch { repo.update { it.copy(shigureDuetEnabled = enabled) } }
                        }) })
                    DynovaText(if (isFa) "هم‌گام با موقعیت پخش + BPM حتی در حالت بی‌صدا و بدون هیچ دسترسی میکروفون. دکمهٔ صدا فقط یک لوپ سنتزشدهٔ محلی در مرورگر پخش می‌کند."
                        else "Local preview: follows playback position + BPM even when muted, no mic access. The sound button plays a synthesised local loop in the browser only.",
                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    // Truthful note: the preview's Shigure sprite sheets are not in this repository, so the
                    // partner is an original pixel sprite drawn at the preview's exact duet geometry.
                    DynovaText(if (isFa) "در این نسخه آرت اصلی شیت‌های Shigure در مخزن نیست؛ هم‌رقص یک اسپرایت پیکسلی اورجینال است که در همان هندسهٔ دوئت (خط رزرو، زمین و نور مشترک) کشیده می‌شود."
                        else "This build ships an original pixel sprite (the preview's Shigure sheets are absent) drawn at the preview's duet geometry: reserved lane, shared ground and shared light.",
                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                }
                }
            }

            // v5.0 Flagship Concert Edge Light-Show & Multi-Style Visualizer Studio!
            item(key = "concert_lightshow_studio") {
                val previewPalette = remember(music, settings.adaptiveAlbumAccent) {
                    val m = music
                    ConcertPalette.fromMusic(
                        primaryArgb = m?.accentColorArgb,
                        secondaryArgb = m?.secondaryAccentArgb,
                        tertiaryArgb = m?.tertiaryAccentArgb,
                        adaptiveEnabled = settings.adaptiveAlbumAccent
                    )
                }
                val canPreviewAnim = screenOn && !DynovaTheme.motion.batterySaverActive && !settings.batterySaverMode

                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(
                        title = if (isFa) "استودیو رقص نور و اکولایزر موزیک" else "CONCERT LIGHT-SHOW & VISUALIZER"
                    )
                    GlassHeroCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)) {
                            // Live Real-Time Hardware-Style Preview Capsule showing exact Light-Show + Visualizer!
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = DynovaSpacing.Space4),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(236.dp)
                                        .height(48.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black)
                                        .border(
                                            width = 0.75.dp,
                                            color = Color.White.copy(alpha = 0.14f),
                                            shape = CircleShape
                                        )
                                        .dynovaEdgeLightShow(
                                            cornerRadius = 24.dp,
                                            mode = settings.edgeLightShowMode,
                                            palette = previewPalette,
                                            isMusicDancing = screenOn && settings.edgeLightShowMode != EdgeLightShowMode.OFF,
                                            intensity = settings.lightShowIntensity,
                                            isCompactPill = true,
                                            arrivalSweepProgress = 0f,
                                            animateContinuously = canPreviewAnim,
                                            agslEnabled = settings.agslLiquidShaderEnabled
                                        )
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        DynovaSpinningVinylDisc(
                                            size = 30.dp,
                                            isPlaying = screenOn,
                                            palette = previewPalette,
                                            animateContinuously = canPreviewAnim
                                        ) { lblSize ->
                                            MusicArtworkView(
                                                artworkKey = music?.artworkCacheKey,
                                                trackSignature = music?.trackSignature ?: "studio_preview",
                                                artworkCache = coord.artworkCache,
                                                size = lblSize,
                                                cornerRadius = lblSize / 2,
                                                rotate = false,
                                                showSoftHalo = false
                                            )
                                        }
                                        DynovaText(
                                            text = if (isFa) "نمونهٔ جلوهٔ نور" else "Lighting preview",
                                            style = DynovaTheme.typography.caption,
                                            color = Color.White,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = 10.dp)
                                        )
                                        DynovaMusicVisualizer(
                                            isPlaying = screenOn,
                                            style = settings.musicVisualizerStyle,
                                            palette = previewPalette,
                                            modifier = Modifier.size(width = 34.dp, height = 20.dp),
                                            compact = false,
                                            animateContinuously = canPreviewAnim
                                        )
                                    }
                                }
                            }

                            // Compact, readable pairs instead of six cramped segments.
                            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                                DynovaText(if (isFa) "سبک نور دور کپسول" else "Capsule lighting style",
                                    style = DynovaTheme.typography.body, color = colors.textHeadline)
                                val lightOptions = listOf(
                                    EdgeLightShowMode.AURORA_FLOW to (if (isFa) "شفق" else "Aurora"),
                                    EdgeLightShowMode.BEAT_PULSE to (if (isFa) "تپش" else "Pulse"),
                                    EdgeLightShowMode.PRISM_SWEEP to (if (isFa) "منشور" else "Prism"),
                                    EdgeLightShowMode.VELVET_GLOW to (if (isFa) "مخملی" else "Velvet"),
                                    EdgeLightShowMode.TWIN_COMETS to (if (isFa) "دنباله‌دار" else "Comets"),
                                    EdgeLightShowMode.OFF to (if (isFa) "خاموش" else "Off")
                                )
                                val lightTop = lightOptions.take(3)
                                val lightBottom = lightOptions.drop(3)
                                DynovaSegmentedControl(
                                    options = lightTop.map { pair -> pair.second },
                                    selectedIndex = lightTop.indexOfFirst { pair -> pair.first == settings.edgeLightShowMode }.coerceAtLeast(0),
                                    onSelect = { idx ->
                                        val mode = lightTop[idx].first
                                        scope.launch { repo.update { it.copy(edgeLightShowMode = mode) } }
                                    })
                                DynovaSegmentedControl(
                                    options = lightBottom.map { pair -> pair.second },
                                    selectedIndex = lightBottom.indexOfFirst { pair -> pair.first == settings.edgeLightShowMode }.coerceAtLeast(0),
                                    onSelect = { idx ->
                                        val mode = lightBottom[idx].first
                                        scope.launch { repo.update { it.copy(edgeLightShowMode = mode) } }
                                    })
                                DynovaText(if (isFa) "حرکت نور شبیه‌سازی‌شده است و به ضرب واقعی موسیقی متصل نیست."
                                    else "Lighting motion is simulated; it does not follow the actual audio beat.",
                                    style = DynovaTheme.typography.caption, color = colors.textSecondary)
                                DynovaSlider(icon = DynovaIcons.Aurora,
                                    title = if (isFa) "شدت درخشش رقص نور" else "Light-show glow intensity",
                                    value = settings.lightShowIntensity, valueRange = 0.2f..1f,
                                    valueText = "${(settings.lightShowIntensity * 100).roundToInt()}%",
                                    onValueChange = { v -> scope.launch { repo.update { it.copy(lightShowIntensity = v) } } })
                            }

                            if (settings.edgeLightShowMode != EdgeLightShowMode.OFF) {
                                DynovaSlider(
                                    title = if (isFa) "شدت درخشش رقص نور" else "Light-Show Luminance",
                                    value = settings.lightShowIntensity,
                                    onValueChange = { v ->
                                        scope.launch { repo.update { it.copy(lightShowIntensity = v) } }
                                    },
                                    valueRange = 0.25f..1.0f,
                                    valueText = "${(settings.lightShowIntensity * 100).roundToInt()}%"
                                )
                            }

                            DynovaDivider()

                            // 2. 5-Style Studio Music Visualizer Selector
                            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                                DynovaText(
                                    text = if (isFa) "جلوهٔ متحرک موسیقی (۵ مدل)" else "Animated music effects (5 styles)",
                                    style = DynovaTheme.typography.body,
                                    color = colors.textHeadline
                                )
                                DynovaText(if (isFa) "این حرکت تزئینی است و فرکانس واقعی صدا را تحلیل نمی‌کند." else "Decorative animation; it does not analyze real audio frequencies.", style = DynovaTheme.typography.caption, color = colors.textSecondary)
                                val visStyles = listOf(
                                    MusicVisualizerStyle.HARMONIC_BARS to (if (isFa) "میله‌ای نوری" else "Harmonic Bars"),
                                    MusicVisualizerStyle.LIQUID_WAVE to (if (isFa) "موج ابریشمی" else "Liquid Wave"),
                                    MusicVisualizerStyle.ORBITAL_RING to (if (isFa) "حلقه کنسرت" else "Orbital Ring"),
                                    MusicVisualizerStyle.DOT_MATRIX to (if (isFa) "ماتریس LED" else "Dot Matrix"),
                                    MusicVisualizerStyle.VINYL_STUDIO to (if (isFa) "گرامافون وینیل" else "Vinyl Studio")
                                )
                                val visTop = visStyles.take(3)
                                val visBottom = visStyles.drop(3)
                                DynovaSegmentedControl(
                                    options = visTop.map { pair -> pair.second },
                                    selectedIndex = visTop.indexOfFirst { pair -> pair.first == settings.musicVisualizerStyle }.coerceAtLeast(0),
                                    onSelect = { idx ->
                                        val st = visTop[idx].first
                                        scope.launch { repo.update { it.copy(musicVisualizerStyle = st, waveformEnabled = true) } }
                                    })
                                DynovaSegmentedControl(
                                    options = visBottom.map { pair -> pair.second },
                                    selectedIndex = visBottom.indexOfFirst { pair -> pair.first == settings.musicVisualizerStyle }.coerceAtLeast(0),
                                    onSelect = { idx ->
                                        val st = visBottom[idx].first
                                        scope.launch { repo.update { it.copy(musicVisualizerStyle = st, waveformEnabled = true) } }
                                    })
                            }

                            DynovaDivider()

                            // 3. Living Apple-Music Aurora Mesh Backdrop + System Audio Output Switcher
                            DynovaSettingRow(
                                icon = DynovaIcons.Aurora,
                                title = if (isFa) "پس‌زمینه شفق زنده پلیر بازشده" else "Living Aurora Player Backdrop",
                                subtitle = if (isFa) {
                                    "امواج نوری سه‌رنگ هماهنگ با کاور آلبوم به سبک Apple Music در حالت بازشده"
                                } else {
                                    "Fluid 3-color album-reactive shader mesh inside the expanded music player"
                                },
                                active = settings.musicAuroraBackdrop,
                                trailing = {
                                    DynovaToggle(
                                        checked = settings.musicAuroraBackdrop,
                                        onCheckedChange = { c ->
                                            scope.launch { repo.update { it.copy(musicAuroraBackdrop = c) } }
                                        }
                                    )
                                }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                            ) {
                                GlassButton(
                                    text = if (isFa) "تست زنده روی جزیره" else "Test Live on Island",
                                    icon = DynovaIcons.Aurora,
                                    primary = true,
                                    onClick = {
                                        coord.startTestScenario(TestScenario.MUSIC)
                                        coord.setDisplayState(IslandDisplayState.EXPANDED)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                GlassButton(
                                    text = if (isFa) "خروجی صدا" else "Audio Output",
                                    icon = DynovaIcons.SpeakerOutput,
                                    onClick = { coord.onOpenAudioOutputSwitcher() },
                                    modifier = Modifier.weight(0.85f)
                                )
                            }
                        }
                    }
                }
            }

            item(key = "track_score_section") {
                TrackScoreSettingsSection(
                    settings = settings,
                    repo = repo,
                    isFa = isFa,
                    accent = DynovaIslandSignals.Ice)
            }

            item(key = "distill_section") {
                DistillSettingsSection(
                    settings = settings,
                    repo = repo,
                    isFa = isFa,
                    onOpenWavExport = { /* WAV export entry lives in the Audio Master card below */ })
            }

            item(key = "paused_music_sleep") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(title = if (isFa) "خواب خودکار موسیقی متوقف‌شده" else "PAUSED MUSIC AUTO-SLEEP")
                    GlassCard {
                        DynovaText(
                            text = if (isFa) "پس از این مدت، موسیقی متوقف‌شده از جزیره پنهان می‌شود." else "Hide paused playback from the island after this interval.",
                            style = DynovaTheme.typography.label,
                            color = colors.textSecondary
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        val timeouts = listOf(15, 45, 120, 0)
                        DynovaSegmentedControl(
                            options = if (isFa) listOf("۱۵ ثانیه", "۴۵ ثانیه", "۲ دقیقه", "هرگز") else listOf("15s", "45s", "2m", "Never"),
                            selectedIndex = timeouts.indexOf(settings.pausedMusicTimeoutSeconds).coerceAtLeast(0),
                            onSelect = { index -> scope.launch { repo.update { it.copy(pausedMusicTimeoutSeconds = timeouts[index]) } } }
                        )
                    }
                }
            }

            item(key = "music_audio_master") {
                MusicAudioMaster(settings = settings, repo = repo)
            }

            // Live Real Now-Playing Inspector (Zero fabricated data!)
            item(key = "now_playing") {
                DynovaSectionHeader(title = if (isFa) "پخش زنده فعلی" else "LIVE MEDIA SESSION")
                Spacer(Modifier.height(DynovaSpacing.Space8))
                val active = music
                if (active == null) {
                    DynovaEmptyState(
                        icon = DynovaIcons.MusicNote,
                        title = if (isFa) "پخش فعالی شناسایی نشد" else "No Active Playback",
                        description = if (isFa) {
                            "موسیقی را در Spotify، YouTube Music یا پلیر دلخواه خود پخش کنید تا بلافاصله با اطلاعات واقعی ظاهر شود."
                        } else {
                            "Start playback in Spotify, YouTube Music, or any standard player to connect live."
                        },
                        actionLabel = if (settings.preferredPlayerPackage.isNotBlank()) {
                            if (isFa) "اجرای پلیر ترجیحی" else "Open Preferred Player"
                        } else null,
                        onAction = if (settings.preferredPlayerPackage.isNotBlank()) {
                            { coord.mediaEngine.openPlayerPackage(settings.preferredPlayerPackage) }
                        } else null
                    )
                } else {
                    var nowMs by remember(active.trackSignature, active.basePositionMs, active.status) {
                        mutableLongStateOf(coord.clock.elapsedRealtime())
                    }
                    LaunchedEffect(active.isPlaying, screenOn, active.trackSignature) {
                        if (active.isPlaying && screenOn) {
                            while (isActive) {
                                kotlinx.coroutines.delay(500L)
                                nowMs = coord.clock.elapsedRealtime()
                            }
                        } else {
                            nowMs = coord.clock.elapsedRealtime()
                        }
                    }
                    val progress = PlaybackPositionCalculator.compute(active, nowMs)

                    GlassHeroCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)
                        ) {
                            MusicArtworkView(
                                artworkKey = active.artworkCacheKey,
                                trackSignature = active.trackSignature,
                                artworkCache = coord.artworkCache,
                                size = DynovaSpacing.Space64,
                                cornerRadius = DynovaRadius.Artwork,
                                rotate = settings.rotateArtworkSubtly && active.isPlaying,
                                showSoftHalo = true
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)
                            ) {
                                DynovaText(
                                    text = "${active.appName} • ${active.status.name}",
                                    style = DynovaTheme.typography.caption,
                                    color = colors.textSecondary
                                )
                                DynovaText(
                                    text = active.title ?: active.appName,
                                    style = DynovaTheme.typography.title,
                                    color = colors.textHeadline,
                                    maxLines = 1
                                )
                                active.artist?.let {
                                    DynovaText(text = it, style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 1)
                                }
                                active.album?.let {
                                    DynovaText(text = it, style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                                }
                            }
                            DynovaWaveform(isPlaying = active.isPlaying, barCount = 5)
                        }
                        Spacer(Modifier.height(DynovaSpacing.Space16))
                        DynovaMusicSeekBar(
                            fraction = progress.fraction,
                            elapsedLabel = TimeFormatter.formatDuration(progress.currentPositionMs),
                            remainingLabel = if (progress.isDurationKnown) {
                                TimeFormatter.formatRemaining(progress.remainingMs)
                            } else {
                                TimeFormatter.UNKNOWN_DURATION_TEXT
                            },
                            isDurationKnown = progress.isDurationKnown,
                            canSeek = active.capabilities.canSeek,
                            onSeekFraction = { f ->
                                val d = active.durationMs ?: return@DynovaMusicSeekBar
                                coord.mediaEngine.seekTo((d * f).toLong())
                            }
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        val thisLoop = musicLoop?.takeIf { it.sessionKey == active.sessionKey && it.trackSignature == active.trackSignature }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                            GlassButton(text = "A", enabled = active.capabilities.canSeek && active.isDurationKnown,
                                onClick = { coord.markMusicLoopStart(); loopFeedback = null }, modifier = Modifier.weight(1f))
                            GlassButton(text = "B", enabled = thisLoop != null && active.capabilities.canSeek,
                                onClick = { loopFeedback = if (coord.markMusicLoopEnd()) null else if (isFa) "فاصلهٔ A تا B باید دست‌کم ۲۵۰ میلی‌ثانیه باشد." else "A–B must span at least 250 ms." },
                                modifier = Modifier.weight(1f))
                            GlassButton(text = if (thisLoop?.enabled == true) { if (isFa) "توقف" else "Pause" } else { if (isFa) "تکرار" else "Loop" },
                                enabled = thisLoop?.endMs != null, onClick = coord::toggleMusicLoop, modifier = Modifier.weight(1f))
                            GlassButton(text = if (isFa) "حذف" else "Clear", enabled = thisLoop != null,
                                onClick = { coord.clearMusicLoop(); loopFeedback = null }, modifier = Modifier.weight(1f))
                        }
                        if (thisLoop != null) {
                            Spacer(Modifier.height(6.dp))
                            val end = thisLoop.endMs?.let(TimeFormatter::formatDuration) ?: "—"
                            DynovaText("A ${TimeFormatter.formatDuration(thisLoop.startMs)}  ·  B $end",
                                style = DynovaTheme.typography.caption, color = colors.textSecondary)
                            DynovaText(if (isFa) "تکرار با فرمان پلیر انجام می‌شود و ممکن است دقیق نباشد." else "Loop uses player seek commands and may not be sample-accurate.",
                                style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        }
                        loopFeedback?.let { DynovaText(it, style = DynovaTheme.typography.caption, color = colors.textSecondary) }
                        Spacer(Modifier.height(DynovaSpacing.Space16))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                        ) {
                            GlassButton(
                                text = if (isFa) "قبلی" else "Prev",
                                icon = DynovaIcons.SkipPrevious,
                                enabled = active.capabilities.canSkipPrevious,
                                onClick = { coord.mediaEngine.skipPrevious() },
                                modifier = Modifier.weight(1f)
                            )
                            GlassButton(
                                text = if (active.isPlaying) {
                                    if (isFa) "توقف" else "Pause"
                                } else {
                                    if (isFa) "پخش" else "Play"
                                },
                                icon = if (active.isPlaying) DynovaIcons.Pause else DynovaIcons.Play,
                                primary = true,
                                enabled = active.capabilities.hasPlayOrPause,
                                onClick = { coord.mediaEngine.togglePlayPause() },
                                modifier = Modifier.weight(1f)
                            )
                            GlassButton(
                                text = if (isFa) "بعدی" else "Next",
                                icon = DynovaIcons.SkipNext,
                                enabled = active.capabilities.canSkipNext,
                                onClick = { coord.mediaEngine.skipNext() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        val liveVolume by coord.mediaVolumePercent.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                        ) {
                            DynovaIcon(DynovaIcons.VolumeUp, null, tint = colors.iconActive)
                            DynovaInlineVolumeBar(
                                volumePercent = liveVolume,
                                accentColor = colors.iconActive,
                                onVolumeChange = coord::onSetMusicVolume,
                                modifier = Modifier.weight(1f)
                            )
                            DynovaText(text = "$liveVolume%", style = DynovaTheme.typography.captionTabular, color = colors.textSecondary)
                        }
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        GlassButton(
                            text = if (isFa) "انتخاب خروجی صدا" else "Choose audio output",
                            icon = DynovaIcons.SpeakerOutput,
                            onClick = coord::onOpenAudioOutputSwitcher,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (active.capabilities.canOpenApp) {
                            Spacer(Modifier.height(DynovaSpacing.Space12))
                            GlassButton(
                                text = if (isFa) "بازکردن ${active.appName}" else "Launch ${active.appName}",
                                icon = DynovaIcons.ExternalLink,
                                onClick = { coord.mediaEngine.openActivePlayerApp() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Multi-session switcher
            if (sessions.isNotEmpty()) {
                item(key = "active_sessions") {
                    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                        DynovaSectionHeader(title = if (isFa) "نشست‌های شناسایی‌شده (${sessions.size})" else "DETECTED SESSIONS (${sessions.size})")
                        GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space8)) {
                            sessions.forEachIndexed { idx, s ->
                                if (idx > 0) DynovaDivider()
                                DynovaSettingRow(
                                    icon = if (s.isPlaying) DynovaIcons.Waveform else DynovaIcons.MusicNote,
                                    title = s.appName,
                                    subtitle = listOfNotNull(s.title, s.artist, s.status.name).joinToString(" • "),
                                    active = s.isSelected,
                                    onClick = { coord.mediaEngine.selectSession(s.sessionKey) },
                                    trailing = {
                                        if (s.isSelected) {
                                            DynovaIcon(DynovaIcons.Check, null, size = DynovaSpacing.IconSizeSmall, tint = colors.iconActive)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Triple-Engine Music Core (M1 + M2 + M3)
            item(key = "triple_music_engines") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(
                        title = if (isFa) "معماری سه‌موتوره تشخیص موسیقی" else "TRIPLE-ENGINE AUDIO CORE"
                    )
                    GlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                            DynovaSettingRow(
                                icon = DynovaIcons.Waveform,
                                title = if (isFa) "موتور اول (M1): نشست زنده MediaSession" else "Engine M1: Active MediaSession Core",
                                subtitle = if (isFa) {
                                    "اتصال مستقیم به Spotify، YouTube Music، Apple Music و پلیرهای استاندارد با تطبیق دقیق توکن"
                                } else {
                                    "Direct realtime MediaController binding for Spotify, YouTube Music & standard players"
                                },
                                active = permissions.notificationListenerEnabled,
                                trailing = {
                                    DynovaIcon(
                                        imageVector = if (permissions.notificationListenerEnabled) DynovaIcons.Check else DynovaIcons.Warning,
                                        contentDescription = null,
                                        size = DynovaSpacing.IconSizeSmall,
                                        tint = colors.iconActive
                                    )
                                }
                            )
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.MusicNote,
                                title = if (isFa) "موتور دوم (M2): توکن و کاور اعلان" else "Engine M2: Notification Token & Cover",
                                subtitle = if (isFa) {
                                    "پشتیبانی از تلگرام، مرورگرها، SoundCloud و پلیرهای خاص + کاور پشتیبان واقعی"
                                } else {
                                    "Captures Telegram, browsers, SoundCloud & OEM players plus real notification cover art"
                                },
                                active = settings.notificationMediaFallbackEnabled,
                                trailing = {
                                    DynovaToggle(
                                        checked = settings.notificationMediaFallbackEnabled,
                                        onCheckedChange = { c ->
                                            scope.launch { repo.update { it.copy(notificationMediaFallbackEnabled = c) } }
                                        }
                                    )
                                }
                            )
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.Headphones,
                                title = if (isFa) "موتور سوم (M3): پایش سخت‌افزار صدا" else "Engine M3: Audio Hardware Guard",
                                subtitle = if (isFa) {
                                    "همگام‌سازی خودکار با خروجی صدای اندروید و پاک‌سازی فوری پلیرهای بسته‌شده"
                                } else {
                                    "Monitors Android AudioPlaybackCallback to catch new streams and clear closed players"
                                },
                                active = settings.audioHardwareGuardEnabled,
                                trailing = {
                                    DynovaToggle(
                                        checked = settings.audioHardwareGuardEnabled,
                                        onCheckedChange = { c ->
                                            scope.launch { repo.update { it.copy(audioHardwareGuardEnabled = c) } }
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // Music Engine Preferences
            item(key = "music_prefs") {
                val prefName = installedApps.firstOrNull { it.packageName == settings.preferredPlayerPackage }?.appName
                    ?: settings.preferredPlayerPackage.ifBlank { if (isFa) "خودکار (پلیر فعال)" else "Automatic (Active Player)" }

                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(title = if (isFa) "تنظیمات موتور موسیقی" else "MUSIC ENGINE SETTINGS")
                    GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space12)) {
                        DynovaSettingRow(
                            icon = DynovaIcons.MusicNote,
                            title = if (isFa) "نمایش موسیقی در کپسول" else "Music Island Enabled",
                            active = settings.musicEnabled,
                            trailing = {
                                DynovaToggle(settings.musicEnabled, { c -> scope.launch { repo.update { it.copy(musicEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Sparkle,
                            title = if (isFa) "اولویت ویژه موسیقی (Music Priority)" else "Music Priority Boost",
                            subtitle = if (isFa) "حفظ اولویت پخش فعال بالاتر از رویدادهای عادی" else "Prioritize active music over routine events",
                            active = settings.musicPriorityBoost,
                            trailing = {
                                DynovaToggle(settings.musicPriorityBoost, { c -> scope.launch { repo.update { it.copy(musicPriorityBoost = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Waveform,
                            title = if (isFa) "رنگ تطبیقی کاور آلبوم" else "Adaptive Album Cover Accent",
                            subtitle = if (isFa) "هماهنگی زنده اکولایزر و هاله نوری با رنگ کاور آهنگ" else "Tint live waveform & ambient glass glow from album artwork",
                            active = settings.adaptiveAlbumAccent,
                            trailing = {
                                DynovaToggle(settings.adaptiveAlbumAccent, { c -> scope.launch { repo.update { it.copy(adaptiveAlbumAccent = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Headphones,
                            title = if (isFa) "پلیر ترجیحی" else "Preferred Player",
                            subtitle = prefName,
                            onClick = { showPlayerSheet = true },
                            trailing = {
                                DynovaIcon(
                                    if (isFa) DynovaIcons.ChevronLeft else DynovaIcons.ChevronRight,
                                    null,
                                    size = DynovaSpacing.IconSizeSmall,
                                    tint = colors.iconInactive
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Eye,
                            title = if (isFa) "نمایش کاور آلبوم" else "Show Album Artwork",
                            subtitle = if (isFa) "کاور واقعی با هاله سفید ظریف بدون رنگ‌آمیزی رابط" else "Real artwork with monochrome halo only",
                            active = settings.showAlbumArtwork,
                            trailing = {
                                DynovaToggle(settings.showAlbumArtwork, { c -> scope.launch { repo.update { it.copy(showAlbumArtwork = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Layers,
                            title = if (isFa) "نمایش نام آلبوم و پلیر" else "Show Album & Player Label",
                            active = settings.showAlbumName && settings.showPlayerBadge,
                            trailing = {
                                DynovaToggle(
                                    checked = settings.showAlbumName,
                                    onCheckedChange = { c ->
                                        scope.launch { repo.update { it.copy(showAlbumName = c, showPlayerBadge = c) } }
                                    }
                                )
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Waveform,
                            title = if (isFa) "موج ریتمیک مونوکروم" else "Rhythmic Playback Waveform",
                            subtitle = if (isFa) "انیمیشن سبک همگام با وضعیت پخش (توقف کامل در مکث)" else "Lightweight cadence synced with play/pause state",
                            active = settings.waveformEnabled,
                            trailing = {
                                DynovaToggle(settings.waveformEnabled, { c -> scope.launch { repo.update { it.copy(waveformEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Refresh,
                            title = if (isFa) "چرخش بسیار ظریف کاور" else "Subtle Vinyl Artwork Rotation",
                            subtitle = if (isFa) "چرخش آرام فقط هنگام پخش فعال" else "Ultra-slow rotation only during active playback",
                            active = settings.rotateArtworkSubtly,
                            trailing = {
                                DynovaToggle(settings.rotateArtworkSubtly, { c -> scope.launch { repo.update { it.copy(rotateArtworkSubtly = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Bluetooth,
                            title = if (isFa) "نشان اتصال هدفون" else "Headphone Transition Pulse",
                            active = settings.headphoneAnimationEnabled,
                            trailing = {
                                DynovaToggle(settings.headphoneAnimationEnabled, { c -> scope.launch { repo.update { it.copy(headphoneAnimationEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        DynovaSlider(
                            title = if (isFa) "پایداری تعویض پلیر (Hysteresis)" else "Multi-Player Hysteresis",
                            subtitle = if (isFa) "جلوگیری از پرش ناگهانی بین چند پلیر" else "Prevents erratic jumps between active sessions",
                            valueText = String.format(Locale.US, "%.1fs", settings.sessionSwitchHysteresisMs / 1000f),
                            value = settings.sessionSwitchHysteresisMs.toFloat(),
                            valueRange = 500f..6000f,
                            onValueChange = { v -> scope.launch { repo.update { it.copy(sessionSwitchHysteresisMs = v.toLong()) } } }
                        )
                    }
                }
            }

            if (loadingApps && installedApps.isEmpty()) {
                item(key = "apps_skeleton") {
                    DynovaGlassSkeleton(rows = 2)
                }
            }
        }

        // Preferred Player Selection Sheet
        val mediaCandidates = remember(installedApps) {
            val mediaOnly = installedApps.filter { it.isMediaCapable }
            (mediaOnly.ifEmpty { installedApps }).take(8)
        }
        DynovaModalSheet(
            visible = showPlayerSheet,
            title = if (isFa) "انتخاب پلیر ترجیحی" else "Select Preferred Player",
            onDismiss = { showPlayerSheet = false }
        ) {
            DynovaSettingRow(
                icon = DynovaIcons.Sparkle,
                title = if (isFa) "خودکار (توصیه‌شده)" else "Automatic (Recommended)",
                active = settings.preferredPlayerPackage.isBlank(),
                onClick = {
                    scope.launch { repo.update { it.copy(preferredPlayerPackage = "") } }
                    showPlayerSheet = false
                }
            )
            mediaCandidates.forEach { app ->
                DynovaDivider()
                DynovaSettingRow(
                    icon = DynovaIcons.MusicNote,
                    title = app.appName,
                    subtitle = app.packageName,
                    active = settings.preferredPlayerPackage == app.packageName,
                    onClick = {
                        scope.launch { repo.update { it.copy(preferredPlayerPackage = app.packageName) } }
                        showPlayerSheet = false
                    }
                )
            }
        }
    }
}

// ============================================================================
// 4. NOTIFICATIONS SCREEN (Privacy + Focus + Per-App Rules + History)
// ============================================================================

@Composable
internal fun NotificationsSettingsScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp,
    onBack: () -> Unit,
    onOpenListenerSettings: () -> Unit
) {
    val coord = deps.coordinator
    val repo = coord.settingsRepository
    val settings by repo.settings.collectAsState()
    val permissions by deps.permissionRepository.permissions.collectAsState()
    val history by coord.notificationEngine.history.collectAsState()
    val historyStatus by coord.notificationEngine.historyStorageStatus.collectAsState()
    var confirmHistoryClear by remember { mutableStateOf(false) }
    val installedApps by deps.installedAppsRepository.installedApps.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian

    var query by remember { mutableStateOf("") }
    var showAppRules by remember { mutableStateOf(false) }
    var editingApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    LaunchedEffect(showAppRules) {
        if (showAppRules) deps.installedAppsRepository.loadIfNeeded()
    }

    Box {
        DynovaPageColumn(
            title = if (isFa) "مدیریت اعلان‌ها و حریم خصوصی" else "Notifications & Privacy",
            subtitle = if (isFa) "فیلتر هوشمند برنامه‌ها، حالت تمرکز و تاریخچه اعلان" else "App rules, Focus Mode, privacy shielding & history",
            bottomInset = bottomInset,
            onBack = onBack
        ) {
            if (!permissions.notificationListenerEnabled || !permissions.notificationListenerConnected) {
                item(key = "notif_perm") {
                    val enabledButDisconnected = permissions.notificationListenerEnabled && !permissions.notificationListenerConnected
                    DynovaEmptyState(
                        icon = DynovaIcons.Bell,
                        title = if (enabledButDisconnected) {
                            if (isFa) "دسترسی روشن است اما سرویس اعلان متصل نیست" else "Notification access is enabled but disconnected"
                        } else {
                            if (isFa) "دسترسی اعلان غیرفعال است" else "Notification access disabled"
                        },
                        description = if (isFa) "برای دریافت پیامک و اعلان‌ها اتصال سرویس اعلان ضروری است."
                            else "The notification listener must be connected to receive SMS and other notifications.",
                        actionLabel = if (enabledButDisconnected) {
                            if (isFa) "تلاش برای اتصال مجدد" else "Try reconnecting"
                        } else { if (isFa) "بازکردن تنظیمات سیستم" else "Open system settings" },
                        onAction = { if (enabledButDisconnected) coord.notificationEngine.requestListenerRebind() else onOpenListenerSettings() }
                    )
                }
            }

            item(key = "universal_notifications") {
                GlassCard {
                    DynovaText(
                        text = if (isFa) "اعلان جامع گوشی" else "Universal phone notifications",
                        style = DynovaTheme.typography.title,
                        color = colors.textHeadline
                    )
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    DynovaText(
                        text = if (isFa) "اعلان برنامه‌ها و سیستم را نمایش می‌دهد. فیلترها و بی‌صداسازی برنامه‌ها پاک و تمرکز دستی خاموش می‌شود؛ تمرکز زمان‌بندی‌شده جداست. دسترسی اعلان اندروید همچنان ضروری است."
                        else "Show app and system notifications. This clears app exclusions and mute rules and turns off manual Focus. Scheduled focus stays separate. Android notification access is still required.",
                        style = DynovaTheme.typography.label,
                        color = colors.textSecondary
                    )
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    GlassButton(
                        text = if (isFa) "فعال‌سازی اعلان همه برنامه‌ها" else "Enable notifications for all apps",
                        icon = DynovaIcons.Bell,
                        primary = true,
                        onClick = { scope.launch { repo.update { current ->
                            current.copy(notificationsEnabled = true, focusModeEnabled = false,
                                filterMode = NotificationFilterMode.ALL_EXCEPT_EXCLUDED,
                                excludedPackages = emptySet(),
                                perAppRules = current.perAppRules.filterValues { it.behavior != PerAppBehavior.MUTED })
                        } } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // v5.0 Notification Arrival & Suction Collapse Choreography Studio!
            item(key = "notif_choreography") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(
                        title = if (isFa) "انیمیشن ورود و بسته شدن پیام‌ها" else "ARRIVAL & COLLAPSE CHOREOGRAPHY"
                    )
                    GlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                            DynovaText(
                                text = if (isFa) "سبک باز شدن و مکش برگشت به دوربین" else "Entry Bloom & Camera Suction Style",
                                style = DynovaTheme.typography.body,
                                color = colors.textHeadline
                            )
                            val entryStyles = listOf(
                                NotificationEntryStyle.LIQUID_BLOOM,
                                NotificationEntryStyle.ELASTIC_POP,
                                NotificationEntryStyle.SILK_GLIDE
                            )
                            DynovaSegmentedControl(
                                options = if (isFa) {
                                    listOf("شفق نوری", "قطره مایع", "ابریشمی")
                                } else {
                                    listOf("Liquid Bloom", "Elastic Pop", "Silk Glide")
                                },
                                selectedIndex = entryStyles.indexOf(settings.notificationEntryStyle).coerceAtLeast(0),
                                onSelect = { idx ->
                                    scope.launch {
                                        repo.update { it.copy(notificationEntryStyle = entryStyles[idx]) }
                                        coord.startTestScenario(TestScenario.NOTIFICATION)
                                    }
                                }
                            )
                            val entryDesc = when (settings.notificationEntryStyle) {
                                NotificationEntryStyle.LIQUID_BLOOM -> if (isFa) {
                                    "موج دوقلوی نور از حفره دوربین در دو بال کپسول + شفاف‌سازی اپتیکال و جمع شدن مکشی سریع."
                                } else {
                                    "Dual-comet light wave radiating from the camera cutout with optical focus clearing and crisp suction exit."
                                }
                                NotificationEntryStyle.ELASTIC_POP -> if (isFa) {
                                    "فنر الاستیک دو‌محوره شبیه قطره جیوه مایع با بازخورد لمسی ظریف هنگام ورود و بسته شدن پیام."
                                } else {
                                    "Elastic dual-axis liquid droplet spring with micro-haptic droplet feedback on arrival and dismissal."
                                }
                                NotificationEntryStyle.SILK_GLIDE -> if (isFa) {
                                    "حرکت فوق‌العاده آرام و مینیمال بدون پرش اضافی — ایده‌آل برای تمرکز روزمره."
                                } else {
                                    "Ultra-calm critically damped glide with zero overshoot — tailored for pure focus."
                                }
                            }
                            DynovaText(
                                text = entryDesc,
                                style = DynovaTheme.typography.caption,
                                color = colors.textSecondary
                            )

                            DynovaDivider()

                            DynovaSlider(
                                title = if (isFa) "مدت نمایش اعلان روی جزیره" else "Alert Display Duration",
                                value = settings.notificationDurationSeconds.toFloat(),
                                onValueChange = { v ->
                                    val secs = v.roundToInt().coerceIn(3, 12)
                                    scope.launch { repo.update { it.copy(notificationDurationSeconds = secs) } }
                                },
                                valueRange = 3f..12f,
                                valueText = if (isFa) "${settings.notificationDurationSeconds} ثانیه"
                                else "${settings.notificationDurationSeconds}s"
                            )

                            DynovaDivider()

                            DynovaSettingRow(
                                icon = DynovaIcons.Aurora,
                                title = if (isFa) "موج نور دور کپسول هنگام ورود پیام" else "Arrival Rim Light Sweep",
                                subtitle = if (isFa) "حرکت دو دنباله‌دار نوری از حفره دوربین هنگام دریافت پیام" else "Dual luminous comet sweep around capsule rim on new alerts",
                                active = settings.notificationLightSweepEnabled,
                                trailing = {
                                    DynovaToggle(
                                        checked = settings.notificationLightSweepEnabled,
                                        onCheckedChange = { c ->
                                            scope.launch { repo.update { it.copy(notificationLightSweepEnabled = c) } }
                                        }
                                    )
                                }
                            )

                            DynovaDivider()

                            DynovaSettingRow(
                                icon = DynovaIcons.Timer,
                                title = if (isFa) "حلقه شمارش معکوس جمع شدن پیام" else "Live Auto-Dismiss Countdown Ring",
                                subtitle = if (isFa) "نمایش کمان ظریف زمان باقی‌مانده قبل از بسته شدن خودکار" else "Subtle luminous arc showing remaining seconds before suction collapse",
                                active = settings.notificationCountdownArc,
                                trailing = {
                                    DynovaToggle(
                                        checked = settings.notificationCountdownArc,
                                        onCheckedChange = { c ->
                                            scope.launch { repo.update { it.copy(notificationCountdownArc = c) } }
                                        }
                                    )
                                }
                            )

                            DynovaDivider()

                            DynovaSettingRow(
                                icon = DynovaIcons.Sparkle,
                                title = if (isFa) "پیشنهادهای پاسخ تک‌ضربه‌ای (Smart Reply)" else "1-Tap Smart Reply Chips",
                                subtitle = if (isFa) "ارسال فوری «باشه 👍»، «مرسی 🙏»، «الان میام» بدون باز کردن کیبورد" else "Send instant 1-tap replies directly via RemoteInput without opening keyboard",
                                active = settings.smartReplyChipsEnabled,
                                trailing = {
                                    DynovaToggle(
                                        checked = settings.smartReplyChipsEnabled,
                                        onCheckedChange = { c ->
                                            scope.launch { repo.update { it.copy(smartReplyChipsEnabled = c) } }
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }

            item(key = "notif_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(title = if (isFa) "کنترل و حریم خصوصی" else "PRIVACY & FOCUS")
                    GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space12)) {
                        DynovaSettingRow(
                            icon = DynovaIcons.Bell,
                            title = if (isFa) "نمایش اعلان در کپسول" else "Island Notifications",
                            active = settings.notificationsEnabled,
                            trailing = {
                                DynovaToggle(settings.notificationsEnabled, { c -> scope.launch { repo.update { it.copy(notificationsEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Reply,
                            title = if (isFa) "پاسخ سریع داخل جزیره (Inline Reply)" else "Inline Quick Reply",
                            subtitle = if (isFa) "پاسخ مستقیم به پیامک، تلگرام و واتس‌اپ بدون خروج از برنامه" else "Reply to Telegram, WhatsApp & SMS directly inside the Island",
                            active = settings.inlineReplyEnabled,
                            trailing = {
                                DynovaToggle(settings.inlineReplyEnabled, { c -> scope.launch { repo.update { it.copy(inlineReplyEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Copy,
                            title = if (isFa) "کپی تک‌ضربه‌ای رمز پویا و کد تایید (OTP)" else "1-Tap OTP & Verification Copy",
                            subtitle = if (isFa) "تشخیص خودکار رمز پویا بانکی و کد ۲مرحله‌ای روی دستگاه" else "Instant on-device bank & 2FA code detection with secure copy",
                            active = settings.otpQuickCopyEnabled,
                            trailing = {
                                DynovaToggle(settings.otpQuickCopyEnabled, { c -> scope.launch { repo.update { it.copy(otpQuickCopyEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.Phone,
                            title = if (isFa) "باز شدن خودکار تماس ورودی" else "Auto-Expand Incoming Calls",
                            subtitle = if (isFa) "نمایش فوری دکمه‌های پاسخ و رد تماس به سبک iOS 18" else "Present Answer & Decline buttons immediately when ringing",
                            active = settings.autoExpandIncomingCall,
                            trailing = {
                                DynovaToggle(settings.autoExpandIncomingCall, { c -> scope.launch { repo.update { it.copy(autoExpandIncomingCall = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.FocusMoon,
                            title = if (isFa) "تمرکز دستی" else "Manual focus",
                            subtitle = if (isFa) "توقف اعلان‌های مزاحم؛ حفظ تماس، تایمر و موسیقی" else "Silence notifications while keeping calls, timers & music",
                            active = settings.focusModeEnabled,
                            trailing = {
                                DynovaToggle(settings.focusModeEnabled, { c -> scope.launch { repo.update { it.copy(focusModeEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.FocusMoon,
                            title = if (isFa) "تمرکز زمان‌بندی‌شده" else "Scheduled focus",
                            subtitle = if (isFa) "روزها و ساعت محلی؛ فقط اعلان جزیره پنهان می‌شود" else "Days and local time; only island notifications are hidden",
                            active = settings.scheduledFocusEnabled,
                            trailing = { DynovaToggle(settings.scheduledFocusEnabled, { enabled -> scope.launch { repo.update { it.copy(scheduledFocusEnabled = enabled) } } }) }
                        )
                        if (settings.scheduledFocusEnabled) {
                            val days = listOf(java.util.Calendar.SATURDAY, java.util.Calendar.SUNDAY, java.util.Calendar.MONDAY,
                                java.util.Calendar.TUESDAY, java.util.Calendar.WEDNESDAY, java.util.Calendar.THURSDAY, java.util.Calendar.FRIDAY)
                            val dayNames = if (isFa) listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه")
                                else listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")
                            DynovaText(if (isFa) "روز شروع برنامه" else "Schedule start days", style = DynovaTheme.typography.body, color = colors.textHeadline)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                days.forEachIndexed { index, day ->
                                    val bit = 1 shl (day - 1)
                                    GlassChip(label = dayNames[index], selected = settings.scheduledFocusDaysMask and bit != 0,
                                        onClick = { scope.launch { repo.update { it.copy(scheduledFocusDaysMask = it.scheduledFocusDaysMask xor bit) } } })
                                }
                            }
                            DynovaSlider(title = if (isFa) "ساعت شروع" else "Start hour", valueText = "%02d:%02d".format(settings.scheduledFocusStartHour, settings.scheduledFocusStartMinute),
                                value = settings.scheduledFocusStartHour.toFloat(), valueRange = 0f..23f,
                                onValueChange = { hour -> scope.launch { repo.update { it.copy(scheduledFocusStartHour = hour.roundToInt()) } } })
                            DynovaSlider(title = if (isFa) "دقیقهٔ شروع" else "Start minute", valueText = "%02d".format(settings.scheduledFocusStartMinute),
                                value = settings.scheduledFocusStartMinute.toFloat(), valueRange = 0f..59f,
                                onValueChange = { minute -> scope.launch { repo.update { it.copy(scheduledFocusStartMinute = minute.roundToInt()) } } })
                            DynovaSlider(title = if (isFa) "ساعت پایان" else "End hour", valueText = "%02d:%02d".format(settings.scheduledFocusEndHour, settings.scheduledFocusEndMinute),
                                value = settings.scheduledFocusEndHour.toFloat(), valueRange = 0f..23f,
                                onValueChange = { hour -> scope.launch { repo.update { it.copy(scheduledFocusEndHour = hour.roundToInt()) } } })
                            DynovaSlider(title = if (isFa) "دقیقهٔ پایان" else "End minute", valueText = "%02d".format(settings.scheduledFocusEndMinute),
                                value = settings.scheduledFocusEndMinute.toFloat(), valueRange = 0f..59f,
                                onValueChange = { minute -> scope.launch { repo.update { it.copy(scheduledFocusEndMinute = minute.roundToInt()) } } })
                            DynovaText(if (isFa) "بازهٔ شبانه به روز شروع تعلق دارد. زمان برابر یعنی غیرفعال؛ تماس، اعلان سیستم و تاریخچه تغییر نمی‌کنند. تمرکز دستی جداست." else "An overnight interval belongs to its start day. Equal times disable it. System calls, notifications and history are unchanged. Manual Focus is separate.",
                                style = DynovaTheme.typography.label, color = colors.textSecondary)
                        }
                        DynovaDivider()
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        DynovaText(
                            text = if (isFa) "حالت حریم خصوصی (Privacy Mode)" else "Privacy Content Redaction",
                            style = DynovaTheme.typography.body,
                            color = colors.textHeadline
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        val modes = listOf(PrivacyMode.OFF, PrivacyMode.LOCKSCREEN_ONLY, PrivacyMode.ALWAYS_HIDE_CONTENT)
                        DynovaSegmentedControl(
                            options = if (isFa) listOf("خاموش", "صفحه قفل", "همیشه پنهان") else listOf("Off", "Lockscreen", "Always"),
                            selectedIndex = modes.indexOf(settings.privacyMode).coerceAtLeast(0),
                            onSelect = { i -> scope.launch { repo.update { it.copy(privacyMode = modes[i]) } } }
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        DynovaDivider()
                        DynovaSettingRow(
                            icon = DynovaIcons.History,
                            title = if (isFa) "ذخیره تاریخچه اعلان‌ها" else "Save Notification History",
                            subtitle = if (isFa) "ذخیره در برنامه؛ ممکن است در پشتیبان دستگاه هم باشد" else "Stored in the app; may also be included in device backup",
                            active = settings.notificationHistoryEnabled,
                            trailing = {
                                DynovaToggle(settings.notificationHistoryEnabled, { c -> scope.launch { repo.update { it.copy(notificationHistoryEnabled = c) } } })
                            }
                        )
                    }
                }
            }

            // App Exclusion & Per-App Customization
            item(key = "app_filter") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(title = if (isFa) "فیلتر و شخصی‌سازی هر برنامه" else "APP FILTER & PER-APP RULES")
                    GlassCard {
                        val filterModes = listOf(NotificationFilterMode.ALL_EXCEPT_EXCLUDED, NotificationFilterMode.ALLOWED_ONLY)
                        DynovaSegmentedControl(
                            options = if (isFa) listOf("همه به‌جز استثنا", "فقط مجازها") else listOf("Exclude List", "Allowed Only"),
                            selectedIndex = filterModes.indexOf(settings.filterMode).coerceAtLeast(0),
                            onSelect = { i -> scope.launch { repo.update { it.copy(filterMode = filterModes[i]) } } }
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        GlassButton(
                            text = if (showAppRules) {
                                if (isFa) "بستن فهرست برنامه‌ها" else "Hide Installed Apps"
                            } else {
                                if (isFa) "انتخاب و تنظیم برنامه‌ها (${settings.excludedPackages.size + settings.perAppRules.size})"
                                else "Manage Per-App Rules (${settings.excludedPackages.size + settings.perAppRules.size})"
                            },
                            icon = DynovaIcons.Grid,
                            onClick = { showAppRules = !showAppRules },
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (showAppRules) {
                            Spacer(Modifier.height(DynovaSpacing.Space12))
                            DynovaTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = if (isFa) "جستجوی نام برنامه..." else "Search installed apps...",
                                leadingIcon = DynovaIcons.Search
                            )
                            Spacer(Modifier.height(DynovaSpacing.Space12))
                            if (installedApps.isEmpty()) {
                                DynovaGlassSkeleton(rows = 3)
                            } else {
                                val filtered = installedApps.filter {
                                    query.isBlank() ||
                                        it.appName.contains(query, ignoreCase = true) ||
                                        it.packageName.contains(query, ignoreCase = true)
                                }.take(20)
                                filtered.forEachIndexed { idx, app ->
                                    if (idx > 0) DynovaDivider()
                                    val isExcluded = app.packageName in settings.excludedPackages
                                    val isAllowed = app.packageName in settings.allowedPackages
                                    val rule = settings.perAppRules[app.packageName]
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .dynovaPressable { editingApp = app }
                                            .padding(vertical = DynovaSpacing.Space12),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                                    ) {
                                        AppPackageBadge(
                                            packageName = app.packageName,
                                            artworkCache = coord.artworkCache,
                                            size = DynovaSpacing.Space32,
                                            fallbackIcon = DynovaIcons.Grid
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            DynovaText(app.appName, style = DynovaTheme.typography.body, color = colors.textHeadline, maxLines = 1)
                                            val tag = buildString {
                                                if (rule != null) append(rule.behavior.name)
                                                if (rule?.hideContent == true) append(" • PRIVATE")
                                            }.ifBlank { app.packageName }
                                            DynovaText(tag, style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                                        }
                                        val enabledForIsland = if (settings.filterMode == NotificationFilterMode.ALL_EXCEPT_EXCLUDED) {
                                            !isExcluded
                                        } else {
                                            isAllowed
                                        }
                                        DynovaToggle(
                                            checked = enabledForIsland,
                                            onCheckedChange = { checked ->
                                                scope.launch {
                                                    repo.update { cur ->
                                                        if (cur.filterMode == NotificationFilterMode.ALL_EXCEPT_EXCLUDED) {
                                                            cur.copy(
                                                                excludedPackages = if (checked) cur.excludedPackages - app.packageName
                                                                else cur.excludedPackages + app.packageName
                                                            )
                                                        } else {
                                                            cur.copy(
                                                                allowedPackages = if (checked) cur.allowedPackages + app.packageName
                                                                else cur.allowedPackages - app.packageName
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Notification History Section
            item(key = "history_section") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(
                        title = if (isFa) "تاریخچه اعلان‌ها (${history.size})" else "RECENT HISTORY (${history.size})",
                        trailingText = if (history.isNotEmpty() || historyStatus == HistoryStorageStatus.ERROR) {
                            if (isFa) "پاک‌کردن همه" else "CLEAR ALL"
                        } else null,
                        onTrailingClick = if (history.isNotEmpty() || historyStatus == HistoryStorageStatus.ERROR) {
                            { confirmHistoryClear = true }
                        } else null
                    )
                    if (historyStatus == HistoryStorageStatus.ERROR) {
                        DynovaText(
                            text = if (isFa) "خواندن یا ذخیرهٔ تاریخچه ناموفق بود. فایل قبلی تا حد امکان حفظ شده است؛ اعلان‌های جدید ممکن است ثبت نشوند." else "History could not be read or saved. The existing file was retained where possible; new notifications may not be recorded.",
                            style = DynovaTheme.typography.body, color = colors.textSecondary
                        )
                        GlassButton(text = if (isFa) "تلاش دوباره" else "Retry", onClick = { scope.launch { coord.notificationEngine.retryHistoryLoad() } })
                    } else if (historyStatus == HistoryStorageStatus.LOADING) {
                        DynovaText(text = if (isFa) "در حال بارگذاری تاریخچه…" else "Loading history…", style = DynovaTheme.typography.body, color = colors.textSecondary)
                    } else if (history.isEmpty()) {
                        DynovaEmptyState(
                            icon = DynovaIcons.History,
                            title = if (isFa) "تاریخچه خالی است" else "No Notification History Yet",
                            description = if (isFa) {
                                "اعلان‌های واقعی دریافت‌شده توسط DYNOVA در این فهرست آرشیو می‌شوند."
                            } else {
                                "Real notifications captured by DYNOVA will appear here for quick access."
                            }
                        )
                    } else {
                        GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space8)) {
                            history.take(25).forEachIndexed { idx, item ->
                                if (idx > 0) DynovaDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (item.canOpen) {
                                                Modifier.dynovaPressable {
                                                    coord.notificationEngine.openNotification(item.notificationKey)
                                                }
                                            } else Modifier
                                        )
                                        .padding(vertical = DynovaSpacing.Space12),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                                ) {
                                    AppPackageBadge(
                                        packageName = item.packageName,
                                        artworkCache = coord.artworkCache,
                                        size = DynovaSpacing.Space32,
                                        fallbackIcon = if (item.wasRedacted) DynovaIcons.Lock else DynovaIcons.Bell
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            DynovaText(item.appName, style = DynovaTheme.typography.caption, color = colors.textSecondary)
                                            DynovaText(
                                                TimeFormatter.formatHourMinute(item.timestampMs),
                                                style = DynovaTheme.typography.captionTabular,
                                                color = colors.textSecondary
                                            )
                                        }
                                        val safeTitle = item.title?.takeIf { it.isNotBlank() }
                                        val safeBody = item.body?.takeIf { it.isNotBlank() }
                                        DynovaText(
                                            text = when {
                                                item.wasRedacted -> if (isFa) "محتوای محافظت‌شده" else "Protected content"
                                                safeTitle != null -> safeTitle
                                                else -> safeBody.orEmpty()
                                            },
                                            style = DynovaTheme.typography.body,
                                            color = colors.textHeadline,
                                            maxLines = 1
                                        )
                                        if (!item.wasRedacted && safeBody != null && safeTitle != null) {
                                            DynovaText(safeBody, style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 2)
                                        }
                                        val historyOtp = item.otpCode?.takeIf { !item.wasRedacted && it.isNotBlank() }
                                        if (historyOtp != null) {
                                            GlassChip(
                                                label = if (isFa) "کپی کد $historyOtp" else "Copy $historyOtp",
                                                icon = DynovaIcons.Copy,
                                                selected = false,
                                                onClick = { coord.onCopyOtpCode(item.notificationKey, historyOtp) }
                                            )
                                        }
                                    }
                                    DynovaIcon(
                                        imageVector = DynovaIcons.Trash,
                                        contentDescription = "Delete",
                                        size = DynovaSpacing.IconSizeSmall,
                                        tint = colors.iconInactive,
                                        modifier = Modifier.dynovaPressable {
                                            scope.launch { coord.notificationEngine.deleteHistoryItem(item.id) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Per-App Customization Modal Sheet (Section 7 #15)
        val selectedApp = editingApp
        BackHandler(enabled = selectedApp != null) { editingApp = null }
        DynovaModalSheet(
            visible = confirmHistoryClear,
            title = if (isFa) "پاک‌کردن تاریخچه؟" else "Clear notification history?",
            onDismiss = { confirmHistoryClear = false }
        ) {
            DynovaText(
                text = if (isFa) "این کار همهٔ تاریخچهٔ محلی اعلان‌ها، از جمله فایل آسیب‌دیده را حذف می‌کند و قابل بازگشت نیست. تنظیمات و اعلان‌های سیستم تغییر نمی‌کنند." else "This permanently removes local notification history, including any unreadable file. Settings and system notifications are not changed.",
                style = DynovaTheme.typography.body, color = colors.textSecondary
            )
            GlassButton(text = if (isFa) "انصراف" else "Cancel", onClick = { confirmHistoryClear = false })
            GlassButton(text = if (isFa) "حذف تاریخچه" else "Delete history", onClick = {
                confirmHistoryClear = false
                scope.launch { coord.notificationEngine.clearHistory() }
            })
        }

        DynovaModalSheet(
            visible = selectedApp != null,
            title = selectedApp?.appName.orEmpty(),
            onDismiss = { editingApp = null }
        ) {
            if (selectedApp != null) {
                val rule = settings.perAppRules[selectedApp.packageName]
                    ?: PerAppRule(packageName = selectedApp.packageName)
                val behaviors = listOf(
                    PerAppBehavior.STANDARD to (if (isFa) "عادی" else "Standard"),
                    PerAppBehavior.COMPACT_ONLY to (if (isFa) "فقط خلاصه" else "Summary only"),
                    PerAppBehavior.PRIORITY_BOOST to (if (isFa) "اولویت بالا" else "Priority"),
                    PerAppBehavior.MUTED to (if (isFa) "بی‌صدا" else "Muted")
                )
                DynovaText(
                    text = if (isFa) "رفتار اختصاصی کپسول برای این برنامه:" else "Capsule behavior for this app:",
                    style = DynovaTheme.typography.label,
                    color = colors.textSecondary
                )
                DynovaSegmentedControl(
                    options = behaviors.map { it.second },
                    selectedIndex = behaviors.indexOfFirst { it.first == rule.behavior }.coerceAtLeast(0),
                    onSelect = { idx ->
                        scope.launch { repo.updatePerAppRule(rule.copy(behavior = behaviors[idx].first)) }
                    }
                )
                DynovaSettingRow(
                    icon = DynovaIcons.Lock,
                    title = if (isFa) "مخفی‌کردن محتوای این برنامه" else "Always Redact Content",
                    active = rule.hideContent,
                    trailing = {
                        DynovaToggle(
                            checked = rule.hideContent,
                            onCheckedChange = { c ->
                                scope.launch { repo.updatePerAppRule(rule.copy(hideContent = c)) }
                            }
                        )
                    }
                )
            }
        }
    }
}
