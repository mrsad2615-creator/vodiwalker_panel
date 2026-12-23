package com.dynova.presentation

import com.dynova.overlay.PixelCompanionStage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynova.designsystem.DynovaAngledBrush
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaEllipticalBrush
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.DynovaPreviewAccents
import com.dynova.designsystem.DynovaRadialProgressRing
import com.dynova.designsystem.DynovaRowChevron
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaSpacing
import com.dynova.designsystem.DynovaStudioInk
import com.dynova.designsystem.DynovaTag
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassCard
import com.dynova.designsystem.GlassHeroCard
import com.dynova.designsystem.GlassIconBubble
import com.dynova.designsystem.dynovaPressable
import com.dynova.designsystem.ink
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.activeMovieDurationMinutes
import com.dynova.domain.model.movieModeActive
import com.dynova.domain.repository.SettingsStorageStatus
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.IslandCoordinator
import com.dynova.overlay.TestScenario
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private class HomeRoute(val icon: ImageVector, val label: String, val detail: String, val screen: DynovaScreen)

/** Four joined route keys under the hero. */
@Composable
private fun HomeRouteGrid(fa: Boolean, onNavigate: (DynovaScreen) -> Unit) {
    val ink = DynovaTheme.ink
    val routes = listOf(
        HomeRoute(DynovaIcons.Layers, if (fa) "فعالیت‌های زنده" else "Live activities",
            if (fa) "پنل‌ها و رفتار فعالیت‌ها" else "Panels and behavior", DynovaScreen.ACTIVITIES),
        HomeRoute(DynovaIcons.Sliders, if (fa) "تنظیمات" else "Settings",
            if (fa) "کنترل تجربهٔ جزیره" else "Island controls", DynovaScreen.SETTINGS),
        HomeRoute(DynovaIcons.Shield, if (fa) "دسترسی‌ها" else "Access",
            if (fa) "وضعیت مجوزها" else "Permission status", DynovaScreen.PERMISSIONS),
        HomeRoute(DynovaIcons.TestLab, if (fa) "عیب‌یابی" else "Diagnostics",
            if (fa) "بررسی عملکرد سرویس‌ها" else "Check service health", DynovaScreen.DIAGNOSTICS)
    )
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(ink.text.copy(alpha = 0.13f)),
        verticalArrangement = Arrangement.spacedBy(1.dp)) {
        routes.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                pair.forEach { route ->
                    val shape = RoundedCornerShape(8.dp)
                    Row(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 57.dp).clip(shape).background(ink.key)
                            .border(1.dp, ink.keyBorder, shape).dynovaPressable(onClick = { onNavigate(route.screen) })
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DynovaIcon(route.icon, contentDescription = null, size = 20.dp, tint = ink.text)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            DynovaText(route.label, style = DynovaTheme.typography.label.copy(fontWeight = FontWeight.Bold), color = ink.text, maxLines = 2)
                            StudioNote(route.detail, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

/** Primary dashboard destinations from the approved Quick Start block. */
@Composable
private fun HomeQuickStart(fa: Boolean, onNavigate: (DynovaScreen) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
        DynovaSectionHeader(title = if (fa) "شروع سریع" else "Quick start")
        GlassCard {
            DynovaSettingRow(
                icon = DynovaIcons.Layers,
                title = if (fa) "فعالیت‌ها و پنل‌ها" else "Activities and panels",
                subtitle = if (fa) "ظاهر و حرکت اختصاصی هر فعالیت" else "Dedicated looks and motion for each activity",
                onClick = { onNavigate(DynovaScreen.ACTIVITIES) }
            )
            DynovaDivider()
            DynovaSettingRow(
                icon = DynovaIcons.Shield,
                title = if (fa) "دسترسی‌ها" else "Permissions",
                subtitle = if (fa) "نمایش، اعلان و تماس" else "Display, notifications, and calls",
                onClick = { onNavigate(DynovaScreen.PERMISSIONS) }
            )
        }
    }
}

/** Ten sample scenarios and the same capsule the overlay draws, without needing overlay access. */
@Composable
private fun HomePreviewStudio(
    coordinator: IslandCoordinator, presentation: IslandPresentation, settings: DynovaSettings,
    quickActions: QuickActionState, screenOn: Boolean, active: TestScenario?, fa: Boolean,
    onNavigate: (DynovaScreen) -> Unit
) {
    val ink = DynovaTheme.ink
    val glow = remember(ink) { DynovaEllipticalBrush(0.8f, 0f, 0.92f, 1f, 0f to ink.cardGlow, 0.57f to ink.cardGlow.copy(alpha = 0f)) }
    val body = remember(ink) { DynovaAngledBrush(145f, 0f to ink.tileBottom, 1f to ink.slotOrCard()) }
    val scenes = listOf(
        Triple(TestScenario.MUSIC, if (fa) "موسیقی" else "Music", DynovaIcons.MusicNote),
        Triple(TestScenario.INCOMING_CALL, if (fa) "تماس" else "Call", DynovaIcons.Phone),
        Triple(TestScenario.NOTIFICATION, if (fa) "اعلان" else "Notification", DynovaIcons.Bell),
        Triple(TestScenario.TIMER, if (fa) "تایمر" else "Timer", DynovaIcons.Timer),
        Triple(TestScenario.CHARGING, if (fa) "شارژ" else "Charging", DynovaIcons.Battery),
        Triple(TestScenario.HEADPHONES, if (fa) "اتصال" else "Connection", DynovaIcons.Headphones),
        Triple(TestScenario.VOLUME_HUD, if (fa) "ولوم" else "Volume", DynovaIcons.Volume),
        Triple(TestScenario.FOCUS_DND, if (fa) "تمرکز" else "Focus", DynovaIcons.FocusMoon),
        Triple(TestScenario.RINGER_SILENT, if (fa) "زنگ" else "Ringer", DynovaIcons.Vibrate),
        Triple(TestScenario.FLASHLIGHT, if (fa) "چراغ‌قوه" else "Torch", DynovaIcons.Flashlight)
    )
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(body).background(glow).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DynovaSectionHeader(title = if (fa) "استودیوی پیش‌نمایش" else "Preview studio")
        StudioNote(if (active != null) {
            if (fa) "حالت نمونه فعال است و ممکن است روی جزیرهٔ شناور هم دیده شود؛ برخی اقدام‌های عمومی همچنان تنظیمات واقعی را تغییر می‌دهند."
            else "Sample mode can also appear in the floating island; some general actions still change real settings."
        } else {
            if (fa) "سناریوهای شبیه‌سازی‌شده؛ بدون کنترل سخت‌افزار گوشی." else "Simulated scenarios; no phone hardware is controlled."
        })
        StudioGrid(scenes, columns = 4, gap = 6.dp) { (scenario, label, icon), cell ->
            StudioSceneTile(icon, label, selected = active == scenario, modifier = cell) {
                coordinator.previewTestScenario(scenario, IslandVisualSize.LARGE)
            }
        }
        EmbeddedIslandStage(coordinator, presentation, settings, quickActions, screenOn)
        val open = presentation.displayState == IslandDisplayState.EXPANDED || presentation.displayState == IslandDisplayState.INTERACTIVE
        DynovaSegmentedControl(
            options = if (fa) listOf("کپسول", "پنل اختصاصی") else listOf("Capsule", "Custom panel"),
            selectedIndex = if (open) 1 else 0,
            onSelect = { index ->
                coordinator.previewTestScenario(
                    active ?: TestScenario.MUSIC,
                    if (index == 0) IslandVisualSize.SMALL else IslandVisualSize.LARGE
                )
            }
        )
        if (active != null) {
            GlassButton(
                text = if (fa) "پایان سناریو" else "Stop scenario",
                modifier = Modifier.fillMaxWidth(),
                onClick = coordinator::stopTestMode
            )
        }
        GlassButton(
            text = if (fa) "شخصی‌سازی" else "Customize",
            modifier = Modifier.fillMaxWidth(),
            onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) }
        )
    }
}

private fun DynovaStudioInk.slotOrCard() = if (this === DynovaStudioInk.Dark) slot else cardBottom

/** Standalone Movie. It starts on a plain tap; only the button inside the Titanium panel needs a hold. */
@Composable
private fun HomeMovieCard(
    active: Boolean, duration: Int, fa: Boolean, onDuration: (Int) -> Unit, onStart: () -> Unit, onStop: () -> Unit
) {
    val ink = DynovaTheme.ink
    val body = remember(ink) { DynovaAngledBrush(145f, 0f to ink.cardTop, 0.7f to ink.cardBottom, 1f to ink.cardBottom) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(body)
            .drawBehind {
                // Three projector beams across the card.
                val beam = Brush.horizontalGradient(listOf(Color.Transparent, ink.beam.copy(alpha = 0.10f), Color.Transparent))
                for (step in -1..1) rotate(-18f, center) {
                    drawRect(beam, topLeft = Offset(-size.width * 0.12f, size.height * (0.06f + 0.30f * step)),
                        size = Size(size.width * 1.24f, size.height * 0.62f))
                }
            }
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column {
            DynovaSectionHeader(title = if (fa) "حالت فیلم" else "Movie mode")
            StudioNote(if (active) { if (fa) "جزیره موقتاً پنهان است؛ تماس‌ها و اعلان‌های گوشی ادامه دارند." else "Island temporarily hidden; phone calls and notifications continue." }
                else { if (fa) "جزیره را موقتاً پنهان کن؛ تماس‌ها و اعلان‌های گوشی ادامه دارند." else "Temporarily hide the island; phone calls and notifications continue." })
        }
        val durations = listOf(0, 30, 60, 120)
        DynovaSegmentedControl(
            options = if (fa) listOf("دستی", "۳۰ دقیقه", "۶۰ دقیقه", "۱۲۰ دقیقه") else listOf("Manual", "30 min", "60 min", "120 min"),
            selectedIndex = durations.indexOf(duration).coerceAtLeast(0),
            onSelect = { index -> onDuration(durations[index]) }
        )
        if (duration !in listOf(0, 30, 60, 120)) StudioNote(if (fa) "آخرین مدت انتخاب‌شده: $duration دقیقه" else "Last duration: $duration min")
        StudioKey(if (active) { if (fa) "پایان حالت فیلم" else "End movie mode" } else { if (fa) "شروع حالت فیلم" else "Start movie mode" },
            modifier = Modifier.fillMaxWidth(), onClick = if (active) onStop else onStart)
    }
}

/** A short, task-oriented home; specialised controls live one level deeper. */
@Composable
internal fun SimpleHomeScreen(deps: DynovaAppDependencies, bottomInset: Dp,
    onNavigate: (DynovaScreen) -> Unit, onToggleMaster: (Boolean) -> Unit) {
    val coord = deps.coordinator
    val settings by coord.settingsRepository.settings.collectAsStateWithLifecycle()
    val storageStatus by coord.settingsRepository.settingsStorageStatus.collectAsStateWithLifecycle()
    val presentation by coord.presentation.collectAsStateWithLifecycle()
    val stats by coord.settingsRepository.dailyStats.collectAsStateWithLifecycle()
    val battery by coord.batteryMonitor.batteryState.collectAsStateWithLifecycle()
    val attachedEngine by DynovaOverlayRuntime.activeEngine.collectAsStateWithLifecycle()
    val superFailed by DynovaOverlayRuntime.superWindowFailed.collectAsStateWithLifecycle()
    val permission by deps.permissionRepository.permissions.collectAsStateWithLifecycle()
    val qa by coord.quickActionState.collectAsStateWithLifecycle()
    val screenOn by coord.batteryMonitor.isScreenInteractive.collectAsStateWithLifecycle()
    val test by coord.activeTestScenario.collectAsStateWithLifecycle()
    val colors = DynovaTheme.colors
    val fa = DynovaTheme.isPersian
    val scope = rememberCoroutineScope()
    var companionDemo by remember { mutableStateOf(false) }
    // Live position for the home stage's duet clock; the demo button also drives it from 0.
    val homeMusicActive = presentation.allActiveActivities
        .filterIsInstance<com.dynova.domain.model.IslandActivity.Music>()
        .firstOrNull()
    var homeMusicPosMs by remember { mutableLongStateOf(-1L) }
    var demoPosMs by remember { mutableLongStateOf(0L) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
    val canTickHome = screenOn && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    LaunchedEffect(homeMusicActive?.trackSignature, homeMusicActive?.isPlaying, canTickHome, companionDemo) {
        if (!canTickHome) return@LaunchedEffect
        if (companionDemo) {
            val start = coord.clock.elapsedRealtime()
            while (isActive) {
                demoPosMs = (coord.clock.elapsedRealtime() - start) % 24360L
                kotlinx.coroutines.delay(120L)
            }
        } else {
            demoPosMs = 0L
            val m = homeMusicActive
            if (m == null || !m.isPlaying) {
                homeMusicPosMs = -1L
            } else {
                while (isActive) {
                    homeMusicPosMs = com.dynova.domain.engine.PlaybackPositionCalculator
                        .compute(m, coord.clock.elapsedRealtime()).currentPositionMs
                    kotlinx.coroutines.delay(250L)
                }
            }
        }
    }
    val movieActive = settings.movieModeActive()
    val windowAttached = attachedEngine != ActiveOverlayEngine.NONE
    val hasNoActiveActivity = presentation.primaryActivity == null && presentation.allActiveActivities.isEmpty()
    val previewReady = permission.anyOverlayReady && settings.islandEnabled && !settings.temporarilyHidden &&
        !movieActive && (presentation.displayState != com.dynova.domain.model.IslandDisplayState.HIDDEN || hasNoActiveActivity)
    val windowVisible = settings.islandEnabled && permission.anyOverlayReady && windowAttached && screenOn &&
        !settings.temporarilyHidden && !movieActive &&
        presentation.displayState != com.dynova.domain.model.IslandDisplayState.HIDDEN
    // Keep the dashboard hero's status vocabulary and precedence identical to the web preview.
    // The detailed connection/setup card below still reports runtime attach and service failures.
    val sceneStatus = when {
        movieActive -> if (fa) "حالت فیلم فعال است" else "Movie mode active"
        !permission.anyOverlayReady -> if (fa) "دسترسی لازم است" else "Access needed"
        previewReady -> if (fa) "جزیره آماده است" else "Island ready"
        else -> if (fa) "جزیره پنهان یا خاموش است" else "Island hidden or off"
    }
    DynovaPageColumn(title = "DYNOVA", subtitle = if (fa) "خانه" else "Home", bottomInset = bottomInset) {
        if (storageStatus == SettingsStorageStatus.ERROR) {
            item(key = "settings_storage_error") {
                GlassCard {
                    DynovaText(if (fa) "خطای ذخیرهٔ تنظیمات" else "Settings storage error", style = DynovaTheme.typography.title, color = colors.textHeadline)
                    Spacer(Modifier.height(8.dp))
                    DynovaText(if (fa) "خواندن یا ذخیره ناموفق بود. تنظیمات قبلی تا حد امکان حفظ می‌شوند؛ فضای دستگاه را بررسی کنید و تغییر را دوباره انجام دهید." else "Reading or saving failed. Previous settings are retained where possible; check device storage and try the change again.", style = DynovaTheme.typography.body, color = colors.textSecondary)
                }
            }
        }
        item(key = "activity_hub") {
            HomeLaunchStage(settings.titanium.enabled, sceneStatus, fa,
                visibilityEnabled = settings.islandEnabled && permission.anyOverlayReady,
                onToggleVisibility = onToggleMaster, onLaunch = { onNavigate(DynovaScreen.ACTIVITY_HUB) })
        }
        item(key = "home_shortcuts") { HomeRouteGrid(fa, onNavigate) }
        if (settings.themeMode != DynovaThemeMode.NOIR_GLASS) {
            item(key = "noir_glass") {
                GlassCard {
                    DynovaText(if (fa) "طراحی تازه: شیشهٔ مشکی" else "New: Noir Glass",
                        style = DynovaTheme.typography.title, color = colors.textHeadline)
                    Spacer(Modifier.height(DynovaSpacing.Space4))
                    DynovaText(if (fa) "سبکی آرام برای برنامه و جزیره، بدون تغییر تنظیمات فعالیت‌ها."
                        else "A calmer look for the app and island, without changing activity settings.",
                        style = DynovaTheme.typography.label, color = colors.textSecondary)
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    GlassButton(text = if (fa) "فعال‌کردن شیشهٔ مشکی" else "Apply Noir Glass",
                        icon = DynovaIcons.Appearance, modifier = Modifier.fillMaxWidth(),
                        onClick = { scope.launch { coord.settingsRepository.update { it.copy(themeMode = DynovaThemeMode.NOIR_GLASS) } } })
                }
            }
        }
        item(key = "preview") {
            HomePreviewStudio(coord, presentation, settings, qa, screenOn, test, fa, onNavigate)
        }
        item(key = "movie_mode") {
            HomeMovieCard(movieActive, settings.activeMovieDurationMinutes(), fa,
                onDuration = { minutes -> scope.launch { coord.settingsRepository.update {
                    if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(movieDurationMinutes = minutes))
                    else it.copy(legacyAdditions = it.legacyAdditions.copy(movieDurationMinutes = minutes))
                } } }, onStart = coord::startMovieMode, onStop = coord::stopMovieMode)
        }
        item(key = "home_quick_start") { HomeQuickStart(fa, onNavigate) }
        item(key = "status") {
            GlassHeroCard {
                val accent = if (windowVisible) DynovaIslandSignals.Emerald else colors.textSecondary
                val setupChecks = listOf(permission.anyOverlayReady, settings.islandEnabled,
                    permission.accessibilityOverlayConnected, permission.notificationListenerConnected)
                val completedChecks = setupChecks.count { it }
                val setupFraction = completedChecks.toFloat() / setupChecks.size
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .background(
                                        color = if (windowVisible) DynovaIslandSignals.Emerald else DynovaIslandSignals.Coral,
                                        shape = CircleShape
                                    )
                            )
                            DynovaText(sceneStatus, style = DynovaTheme.typography.caption, color = accent, maxLines = 2)
                        }
                        DynovaText(if (windowAttached) {
                            if (fa) "پنجرهٔ جزیره متصل است" else "Island window attached"
                        } else {
                            if (fa) "پنجرهٔ جزیره متصل نیست" else "Island window not attached"
                        }, style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        DynovaText(if (fa) "جزیرهٔ پویا" else "Dynamic island",
                            style = DynovaTheme.typography.titleLarge, color = colors.textHeadline)
                        DynovaText(if (presentation.isTestModeActive) {
                            if (fa) "فعالیت نمونه" else "Sample activity"
                        } else if (!permission.anyOverlayReady) {
                            if (fa) "برای شروع، دسترسی نمایش را فعال کنید" else "Enable display access to get started"
                        } else if (!settings.islandEnabled) {
                            if (fa) "جزیره خاموش است" else "Island is off"
                        } else if (settings.temporarilyHidden || settings.movieModeActive()) {
                            if (fa) "جزیره پنهان است" else "Island is hidden"
                        } else if (!windowAttached) {
                            if (fa) "در انتظار اتصال پنجره" else "Waiting for window"
                        } else {
                            if (fa) "آماده برای فعالیت" else "Ready for activity"
                        }, style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 2)
                    }
                    DynovaRadialProgressRing(progress = setupFraction, color = accent, size = 62.dp, strokeWidth = 4.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DynovaText("$completedChecks/${setupChecks.size}", style = DynovaTheme.typography.labelTabular,
                                color = colors.textHeadline, maxLines = 1)
                            DynovaText(if (fa) "تنظیم" else "setup", style = DynovaTheme.typography.caption,
                                color = colors.textSecondary, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(DynovaSpacing.Space12))
                DynovaSettingRow(icon = DynovaIcons.Island, title = if (fa) "جزیرهٔ پویا" else "Dynamic island",
                    subtitle = when {
                        !permission.anyOverlayReady -> if (fa) "برای شروع، دسترسی نمایش را فعال کنید" else "Enable display access to get started"
                        permission.accessibilityOverlayEnabled && !permission.accessibilityOverlayConnected ->
                            if (fa) "دسترسی روشن است اما سرویس متصل نیست" else "Accessibility enabled, but the service is disconnected"
                        !settings.islandEnabled -> if (fa) "خاموش" else "Off"
                        settings.temporarilyHidden -> if (fa) "موقتاً پنهان است" else "Temporarily hidden"
                        settings.movieModeActive() -> if (fa) "حالت فیلم روشن است؛ جزیره پنهان است" else "Movie mode is on; island hidden"
                        attachedEngine == ActiveOverlayEngine.NONE && superFailed -> if (fa) "اتصال پنجره ناموفق؛ دسترسی نمایش شناور را بررسی کنید" else "Window attach failed; check display-over-apps access"
                        attachedEngine == ActiveOverlayEngine.NONE -> if (fa) "روشن؛ اتصال پنجره هنوز برقرار نیست" else "Enabled; window not attached yet"
                        superFailed -> if (fa) "موتور پشتیبان فعال است؛ پنجرهٔ دسترس‌پذیری متصل نشد" else "Fallback active; accessibility window failed"
                        settings.titanium.enabled && settings.titanium.hideInLandscape &&
                            androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ->
                            if (fa) "تیتانیوم در حالت افقی پنهان است" else "Titanium is hidden in landscape"
                        presentation.displayState == com.dynova.domain.model.IslandDisplayState.HIDDEN ->
                            if (fa) "سرویس متصل است؛ جزیره در انتظار فعالیت است" else "Window attached; waiting for an activity"
                        else -> if (fa) "پنجرهٔ جزیره متصل است" else "Island window attached"
                    }, active = settings.islandEnabled && permission.anyOverlayReady)
                Spacer(Modifier.height(DynovaSpacing.Space8))
                GlassButton(text = if (fa) "بررسی جایگاه و اتصال" else "Check placement and connection", icon = DynovaIcons.Shield,
                    modifier = Modifier.fillMaxWidth(), primary = !permission.anyOverlayReady, onClick = { onNavigate(DynovaScreen.PERMISSIONS) })
            }
        }
        item(key = "home_daily_stats") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DynovaSectionHeader(title = if (fa) "فعالیت‌های امروز" else "Today")
                val entries = listOf(
                    (if (fa) "فعالیت‌ها" else "Events") to stats.activitiesCount.toString(),
                    (if (fa) "اعلان‌های دریافتی" else "Notifications") to stats.notificationsReceived.toString(),
                    (if (fa) "آهنگ‌های پخش‌شده" else "Tracks played") to stats.tracksPlayed.toString(),
                    (if (fa) "شارژ باتری" else "Battery level") to (battery?.let { "${it.percentage}%" } ?: "—")
                )
                entries.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (label, value) ->
                            GlassCard(modifier = Modifier.weight(1f)) {
                                DynovaText(value, style = DynovaTheme.typography.titleLarge, color = colors.textHeadline)
                                Spacer(Modifier.height(4.dp))
                                DynovaText(label, style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                            }
                        }
                    }
                }
                DynovaText(if (fa) "شمارنده‌ها رویدادهای ثبت‌شده در برنامه را نشان می‌دهند." else "Counts reflect events recorded by the app.",
                    style = DynovaTheme.typography.caption, color = colors.textSecondary)
            }
        }
        if (settings.companionEnabled) item(key = "pixel_companion") {
            GlassCard {
                DynovaText(if (fa) "همراه پیکسلی" else "Pixel companion", style = DynovaTheme.typography.title, color = colors.textHeadline)
                Spacer(Modifier.height(8.dp))
                val homeMusic = homeMusicActive
                PixelCompanionStage(
                    playing = companionDemo || homeMusic?.isPlaying == true,
                    screenOn = screenOn, batterySaver = settings.batterySaverMode,
                    // Preview home stage: 214dp with the duet on, 196dp solo.
                    height = if (settings.shigureDuetEnabled) 214.dp else 196.dp,
                    stageFx = settings.companionStageFx, intensity = settings.companionIntensity,
                    accent = homeMusic?.accentColorArgb?.let { Color(it) } ?: com.dynova.designsystem.DynovaStudioPalette.StudioPink,
                    secondaryAccent = homeMusic?.secondaryAccentArgb?.let { Color(it) } ?: com.dynova.designsystem.DynovaStudioPalette.StudioViolet,
                    tertiaryAccent = homeMusic?.tertiaryAccentArgb?.let { Color(it) } ?: com.dynova.designsystem.DynovaStudioPalette.ElectricCyan,
                    bpm = homeMusic?.bpm ?: 0,
                    sectionLabel = if (fa) "استراحت" else "REST",
                    phraseLabel = "AABA",
                    duetOn = settings.shigureDuetEnabled,
                    positionMs = if (companionDemo) demoPosMs else homeMusicPosMs.takeIf { it >= 0L },
                    onToggleDuet = { on -> scope.launch {
                        coord.settingsRepository.update { it.copy(shigureDuetEnabled = on) }
                    } }
                )
                Spacer(Modifier.height(8.dp))
                // The stage draws real lighting and real playback-driven motion, but it does not
                // analyse the audio: no beat detection exists in this app. Saying so here is the
                // difference between a decorative stage and a claim about synchronisation.
                DynovaText(
                    if (fa) "حرکت با وضعیت پخش جلو می‌رود؛ تحلیل ضرب صدا در این نسخه نیست. BPM فقط وقتی نمایش داده می‌شود که اپ پخش‌کننده خودش اعلامش کند."
                    else "Motion follows playback state; there is no beat analysis in this build. BPM appears only when the player itself reports it.",
                    style = DynovaTheme.typography.caption, color = colors.textSecondary
                )
                Spacer(Modifier.height(8.dp))
                GlassButton(text = if (companionDemo) { if (fa) "پایان نمونه" else "Stop demo" } else { if (fa) "نمونهٔ رقص" else "Dance demo" },
                    onClick = { companionDemo = !companionDemo }, modifier = Modifier.fillMaxWidth())
            }
        }
        // Task controls stay above the fold (6.4.5 home contract); LUNA remains reachable on Home & Studio.
        item(key = "luna_home") {
            LunaHomeCard(settings = settings, screenOn = screenOn, onOpenStudio = { onNavigate(DynovaScreen.LUNA_STUDIO) })
        }
    }
}

@Composable
internal fun SimpleSettingsScreen(deps: DynovaAppDependencies, bottomInset: Dp, onNavigate: (DynovaScreen) -> Unit) {
    val fa = DynovaTheme.isPersian
    val colors = DynovaTheme.colors
    val settings by deps.coordinator.settingsRepository.settings.collectAsStateWithLifecycle()
    val volume by deps.coordinator.mediaVolumePercent.collectAsStateWithLifecycle()
    val attachedEngine by DynovaOverlayRuntime.activeEngine.collectAsStateWithLifecycle()
    val active = settings.islandEnabled && !settings.temporarilyHidden && !settings.movieModeActive() &&
        attachedEngine != ActiveOverlayEngine.NONE
    DynovaPageColumn(title = if (fa) "تنظیمات" else "Settings",
        subtitle = if (fa) "هر بخش در جای خودش" else "Everything in its place", bottomInset = bottomInset) {
        item(key = "settings_summary") {
            GlassHeroCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    GlassIconBubble(icon = DynovaIcons.Island, active = active, size = 44.dp, accent = DynovaPreviewAccents.Music)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        DynovaText(if (fa) "جزیرهٔ پویا" else "Dynamic island",
                            style = DynovaTheme.typography.title, color = colors.textHeadline)
                        // Reference parity: a live dot plus one sentence of state, not a second headline.
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .background(
                                        color = if (active) DynovaIslandSignals.Emerald else DynovaIslandSignals.Coral,
                                        shape = CircleShape
                                    )
                            )
                            DynovaText(if (active) {
                                if (fa) "فعال — آمادهٔ نمایش" else "Live — ready"
                            } else {
                                if (fa) "خاموش" else "Off"
                            }, style = DynovaTheme.typography.label,
                                color = if (active) DynovaIslandSignals.Emerald else colors.textSecondary, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        (if (fa) "تم" else "Theme") to settings.themeMode.name.replace('_', ' '),
                        (if (fa) "صدا" else "Sound") to "$volume%",
                        (if (fa) "زبان" else "Lang") to if (fa) "FA" else "EN"
                    ).forEachIndexed { index, (label, value) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            DynovaText(label, style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                            // Theme value follows the accent used by the active theme row, as in the preview.
                            DynovaText(value, style = DynovaTheme.typography.label,
                                color = if (index == 0) DynovaPreviewAccents.Music else colors.textHeadline, maxLines = 1)
                        }
                    }
                }
            }
        }
        item(key = "settings_island") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (fa) "جزیره" else "Island", accent = DynovaPreviewAccents.Rose)
                GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Island, accent = DynovaPreviewAccents.Music, title = if (fa) "جزیرهٔ تیتانیوم" else "Titanium Island",
                    subtitle = if (fa) "حالت مستقل و تنظیمات اختصاصی" else "Independent mode & controls",
                    onClick = { onNavigate(DynovaScreen.TITANIUM) }, trailing = { DynovaRowChevron() })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Layers, accent = DynovaPreviewAccents.Privacy, title = if (fa) "امکانات تازهٔ جزیرهٔ قبلی" else "Original island additions",
                    subtitle = if (fa) "پنل جمع‌وجور و گزینه‌های تیتانیوم" else "Compact panel and Titanium-inspired options",
                    onClick = { onNavigate(DynovaScreen.LEGACY_ADDITIONS) }, trailing = { DynovaRowChevron() })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Layers, accent = DynovaPreviewAccents.Rose, title = if (fa) "نمایه‌های ذخیره‌شده" else "Saved island profiles",
                    subtitle = if (fa) "ذخیره و بازیابی شخصی‌سازی جزیره" else "Save and restore island customization",
                    onClick = { onNavigate(DynovaScreen.PROFILES) }, trailing = { DynovaRowChevron() })
                }
            }
        }
        item(key = "settings_look_sound") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (fa) "ظاهر و صدا" else "Look & sound", accent = DynovaPreviewAccents.Music)
                GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Appearance, accent = DynovaPreviewAccents.Rose, title = if (fa) "ظاهر و زبان" else "Appearance & language",
                    subtitle = if (fa) "تم، شیشه و زبان برنامه" else "Theme, glass and language", onClick = { onNavigate(DynovaScreen.APPEARANCE) }, trailing = { SettingsValueChevron { DynovaTag(settings.themeMode.name.replace('_', ' '), DynovaPreviewAccents.Music) } })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.MusicNote, accent = DynovaPreviewAccents.Music, title = if (fa) "موسیقی" else "Music",
                    subtitle = if (fa) "پخش‌کننده و جلوه‌ها" else "Player and effects", onClick = { onNavigate(DynovaScreen.MUSIC) }, trailing = { SettingsValueChevron { DynovaTag("$volume%", DynovaPreviewAccents.Music) } })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Bell, accent = DynovaPreviewAccents.Alert, title = if (fa) "اعلان‌ها" else "Notifications",
                    subtitle = if (fa) "حریم خصوصی، برنامه‌ها و پاسخ" else "Privacy, apps and replies", onClick = { onNavigate(DynovaScreen.NOTIFICATIONS) }, trailing = { SettingsValueChevron {
                        if (settings.focusModeEnabled) DynovaTag(if (fa) "تمرکز" else "Focus", DynovaPreviewAccents.Music)
                    } })
                }
            }
        }
        item(key = "settings_privacy_control") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (fa) "حریم و کنترل" else "Privacy & control", accent = DynovaPreviewAccents.Privacy)
                GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Move, accent = DynovaPreviewAccents.Privacy, title = if (fa) "جایگاه و ژست‌ها" else "Position & gestures",
                    subtitle = if (fa) "تنظیمات پیشرفتهٔ جزیره" else "Advanced island controls", onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) }, trailing = { DynovaRowChevron() })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Shield, accent = DynovaPreviewAccents.Privacy, title = if (fa) "دسترسی‌ها" else "Permissions",
                    subtitle = if (fa) "نمایش، اعلان‌ها و تماس" else "Display, notifications and calls", onClick = { onNavigate(DynovaScreen.PERMISSIONS) }, trailing = { DynovaRowChevron() })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.TestLab, accent = DynovaPreviewAccents.Call, title = if (fa) "عیب‌یابی" else "Diagnostics",
                    subtitle = if (fa) "وضعیت سرویس و راهنما" else "Service status and help", onClick = { onNavigate(DynovaScreen.DIAGNOSTICS) }, trailing = { DynovaRowChevron() })
                }
            }
        }
    }
}

@Composable
private fun SettingsValueChevron(tag: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12), verticalAlignment = Alignment.CenterVertically) {
        tag()
        DynovaRowChevron()
    }
}
