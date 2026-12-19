package com.dynova.presentation

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.isActive
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaPreviewAccents
import com.dynova.designsystem.DynovaRadialProgressRing
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.GlassIconBubble
import com.dynova.designsystem.dynovaPressable
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaSpacing
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassChip
import com.dynova.designsystem.GlassCard
import com.dynova.designsystem.GlassHeroCard
import com.dynova.domain.repository.SettingsStorageStatus
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.visualSize
import com.dynova.domain.model.forIslandRendering
import com.dynova.domain.model.movieModeActive
import com.dynova.domain.model.activeMovieDurationMinutes
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.TestScenario
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    val health by coord.diagnostics.health.collectAsStateWithLifecycle()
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
    val maxWidth = (LocalConfiguration.current.screenWidthDp.dp - 64.dp).coerceIn(220.dp, 380.dp)
    DynovaPageColumn(title = "DYNOVA", subtitle = if (fa) "جزیرهٔ شما، به سبک خودتان" else "Your island, your style", bottomInset = bottomInset) {
        if (storageStatus == SettingsStorageStatus.ERROR) {
            item(key = "settings_storage_error") {
                GlassCard {
                    DynovaText(if (fa) "خطای ذخیرهٔ تنظیمات" else "Settings storage error", style = DynovaTheme.typography.title, color = colors.textHeadline)
                    Spacer(Modifier.height(8.dp))
                    DynovaText(if (fa) "خواندن یا ذخیره ناموفق بود. تنظیمات قبلی تا حد امکان حفظ می‌شوند؛ فضای دستگاه را بررسی کنید و تغییر را دوباره انجام دهید." else "Reading or saving failed. Previous settings are retained where possible; check device storage and try the change again.", style = DynovaTheme.typography.body, color = colors.textSecondary)
                }
            }
        }
        item(key = "status") {
            GlassHeroCard {
                val windowAttached = attachedEngine != ActiveOverlayEngine.NONE
                val windowVisible = settings.islandEnabled && windowAttached &&
                    !settings.temporarilyHidden && !settings.movieModeActive()
                val accent = if (windowVisible) DynovaIslandSignals.Emerald else colors.textSecondary
                // This is a configuration indicator, not a health or performance score.
                val setupFraction = (if (permission.anyOverlayReady) .45f else 0f) +
                    (if (settings.islandEnabled) .30f else 0f) +
                    (if (permission.accessibilityOverlayConnected) .15f else 0f) +
                    (if (permission.notificationListenerConnected) .10f else 0f)
                // Reference (dynova-preview.html, PrimaryScreens::DashboardScreen / SimpleScreens::SimpleHomeScreen)
                // leads with a live dot + "island is live/off", then the hero title, then the concrete
                // window state. The previous order buried the headline under the technical status line.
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
                            DynovaText(if (windowVisible) {
                                if (fa) "جزیره زنده است" else "Island is live"
                            } else {
                                if (fa) "جزیره خاموش است" else "Island is off"
                            }, style = DynovaTheme.typography.caption,
                                color = if (windowVisible) DynovaIslandSignals.Emerald else DynovaIslandSignals.Coral,
                                maxLines = 1)
                        }
                        DynovaText(if (windowVisible) {
                            if (fa) "پنجرهٔ جزیره متصل است" else "Island window attached"
                        } else {
                            if (fa) "پنجرهٔ جزیره متصل نیست" else "Island window not attached"
                        }, style = DynovaTheme.typography.caption, color = accent)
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
                            DynovaText("${(setupFraction * 100).roundToInt()}%", style = DynovaTheme.typography.labelTabular,
                                color = colors.textHeadline, maxLines = 1)
                            DynovaText(if (fa) "تنظیم" else "setup", style = DynovaTheme.typography.caption,
                                color = colors.textSecondary, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(DynovaSpacing.Space12))
                DynovaSectionHeader(title = if (fa) "دسترسی سریع" else "QUICK ACCESS")
                Spacer(Modifier.height(DynovaSpacing.Space8))
                // Reference parity (dynova-preview.html DashboardScreen): the hero carries exactly four
                // premium quick actions — Activities, Settings, Permissions, Diagnostics — in one row, and
                // they are single-select targets rather than a scrolling grid of six.
                val shortcuts = listOf(
                    Triple(DynovaIcons.Layers, if (fa) "فعالیت‌ها" else "Activities", DynovaScreen.ACTIVITIES),
                    Triple(DynovaIcons.Sliders, if (fa) "تنظیمات" else "Settings", DynovaScreen.SETTINGS),
                    Triple(DynovaIcons.Shield, if (fa) "دسترسی‌ها" else "Permissions", DynovaScreen.PERMISSIONS),
                    Triple(DynovaIcons.TestLab, if (fa) "عیب‌یابی" else "Diagnostics", DynovaScreen.DIAGNOSTICS)
                )
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    shortcuts.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { (icon, label, screen) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.weight(1f).dynovaPressable { onNavigate(screen) }) {
                                    GlassIconBubble(icon = icon, contentDescription = label)
                                    DynovaText(label, style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                                }
                            }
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
                    }, active = settings.islandEnabled && permission.anyOverlayReady,
                    trailing = { DynovaToggle(settings.islandEnabled && permission.anyOverlayReady, onToggleMaster) })
                Spacer(Modifier.height(DynovaSpacing.Space8))
                GlassButton(text = if (fa) "بررسی جایگاه و اتصال" else "Check placement and connection", icon = DynovaIcons.Shield,
                    modifier = Modifier.fillMaxWidth(), primary = !permission.anyOverlayReady, onClick = { onNavigate(DynovaScreen.PERMISSIONS) })
            }
        }
        item(key = "movie_mode") {
            GlassCard {
                DynovaSectionHeader(title = if (fa) "حالت فیلم" else "MOVIE MODE")
                Spacer(Modifier.height(8.dp))
                DynovaText(if (fa) "جزیره، از جمله نمایش تماس و اعلان در آن، پنهان می‌شود؛ اعلان‌ها و تماس‌های خود گوشی ادامه دارند."
                    else "The island, including its call and notification display, is hidden; system calls and notifications continue.",
                    style = DynovaTheme.typography.label, color = colors.textSecondary)
                Spacer(Modifier.height(8.dp))
                val durations = listOf(0, 30, 60, 120)
                DynovaSegmentedControl(options = if (fa) listOf("دستی", "۳۰د", "۶۰د", "۱۲۰د") else listOf("Manual", "30m", "60m", "120m"),
                    selectedIndex = durations.indexOf(settings.activeMovieDurationMinutes()),
                    onSelect = { i -> scope.launch { coord.settingsRepository.update {
                        if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(movieDurationMinutes = durations[i]))
                        else it.copy(legacyAdditions = it.legacyAdditions.copy(movieDurationMinutes = durations[i]))
                    } } })
                Spacer(Modifier.height(8.dp))
                if (settings.activeMovieDurationMinutes() !in durations) {
                    DynovaText(if (fa) "آخرین مدت انتخاب‌شده: ${settings.activeMovieDurationMinutes()} دقیقه" else "Last duration: ${settings.activeMovieDurationMinutes()} min",
                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                }
                if (settings.movieModeActive()) {
                    GlassButton(text = if (fa) "پایان حالت فیلم" else "End movie mode", icon = DynovaIcons.Eye,
                        modifier = Modifier.fillMaxWidth(), onClick = coord::stopMovieMode)
                } else {
                    GlassButton(text = if (fa) "شروع حالت فیلم" else "Start movie mode", icon = DynovaIcons.EyeOff,
                        modifier = Modifier.fillMaxWidth(), onClick = coord::startMovieMode)
                }
            }
        }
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
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (fa) "پیش‌نمایش زنده" else "LIVE PREVIEW")
                GlassCard {
                    DynovaText(if (test != null) {
                        if (fa) "حالت نمونه فعال است و ممکن است روی جزیرهٔ شناور هم دیده شود؛ برخی اقدام‌های عمومی همچنان تنظیمات واقعی را تغییر می‌دهند." else "Sample mode can also appear in the floating island; some general actions still change real settings."
                    } else {
                        if (fa) "نمای فعلی جزیره را می‌بینید. برای بررسی پنل‌ها یک فعالیت نمونه انتخاب کنید." else "Showing the current island. Choose a sample activity to explore its panel."
                    }, style = DynovaTheme.typography.label, color = colors.textSecondary)
                    Spacer(Modifier.height(12.dp))
                    val examples = listOf(
                        Triple(TestScenario.MUSIC, if (fa) "موسیقی" else "Music", DynovaIcons.MusicNote),
                        Triple(TestScenario.INCOMING_CALL, if (fa) "تماس" else "Call", DynovaIcons.Phone),
                        Triple(TestScenario.NOTIFICATION, if (fa) "اعلان" else "Notification", DynovaIcons.Bell),
                        Triple(TestScenario.TIMER, if (fa) "تایمر" else "Timer", DynovaIcons.Timer),
                        Triple(TestScenario.CHARGING, if (fa) "شارژ" else "Charging", DynovaIcons.Battery),
                        Triple(TestScenario.HEADPHONES, if (fa) "هدفون" else "Headphones", DynovaIcons.Headphones),
                        Triple(TestScenario.VOLUME_HUD, if (fa) "صدا" else "Volume", DynovaIcons.Volume),
                        Triple(TestScenario.FOCUS_DND, if (fa) "تمرکز" else "Focus", DynovaIcons.FocusMoon),
                        Triple(TestScenario.RINGER_SILENT, if (fa) "زنگ" else "Ringer", DynovaIcons.Silent),
                        Triple(TestScenario.FLASHLIGHT, if (fa) "چراغ‌قوه" else "Flashlight", DynovaIcons.Flashlight)
                    )
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        examples.forEach { (scenario, label, icon) ->
                            GlassChip(label = label, selected = test == scenario, icon = icon,
                                onClick = { coord.previewTestScenario(scenario, IslandVisualSize.LARGE) })
                        }
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).clip(RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(painterResource(R.drawable.dynova_home_silver_flow), contentDescription = null,
                            modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                            Color.Black.copy(alpha = .35f), Color.Black.copy(alpha = .68f), Color.Black.copy(alpha = .82f)
                        ))))
                        val islandSettings = settings.forIslandRendering()
                        DynovaTheme(settings = islandSettings, animateThemeTransition = false) {
                            DynovaIslandCapsule(presentation = presentation, settings = islandSettings, coordinator = coord,
                                artworkCache = coord.artworkCache, quickActionState = qa, screenInteractive = screenOn,
                                maxAvailableWidth = maxWidth, isInlinePreview = true)
                        }
                    }
                    DynovaSegmentedControl(options = if (fa) listOf("خلاصه", "پنل فعالیت") else listOf("Summary", "Activity panel"),
                        selectedIndex = if (presentation.displayState == com.dynova.domain.model.IslandDisplayState.EXPANDED ||
                            presentation.displayState == com.dynova.domain.model.IslandDisplayState.INTERACTIVE) 1 else 0,
                        onSelect = { coord.previewTestScenario(test ?: TestScenario.MUSIC, if (it == 0) IslandVisualSize.SMALL else IslandVisualSize.LARGE) })
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                        GlassButton(text = if (fa) "شخصی‌سازی" else "Customize", icon = DynovaIcons.Sliders,
                            onClick = { onNavigate(DynovaScreen.ACTIVITIES) }, modifier = Modifier.weight(1f))
                        if (test != null) GlassButton(text = if (fa) "پایان تست" else "Stop test", icon = DynovaIcons.Close,
                            onClick = coord::stopTestMode, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        item(key = "activity_hub") {
            GlassButton(text = if (fa) "مرکز فعالیت‌ها" else "Activity hub", icon = DynovaIcons.Layers,
                modifier = Modifier.fillMaxWidth(), primary = true, onClick = { onNavigate(DynovaScreen.ACTIVITY_HUB) })
        }
        item(key = "home_daily_stats") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DynovaSectionHeader(title = if (fa) "فعالیت‌های امروز" else "TODAY")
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
        item(key = "home_system_studio") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DynovaSectionHeader(title = if (fa) "کنترل و مهندسی سیستم" else "SYSTEM STUDIO")
                GlassCard {
                    DynovaSettingRow(icon = DynovaIcons.Sliders,
                        title = if (fa) "شخصی‌سازی کپسول و ژست‌ها" else "Capsule customization & gestures",
                        subtitle = if (fa) "اندازه، موقعیت و حرکات" else "Size, position and gestures",
                        onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) })
                    DynovaDivider()
                    DynovaSettingRow(icon = DynovaIcons.Shield,
                        title = if (fa) "مدیریت دسترسی‌ها" else "Permissions & compatibility",
                        subtitle = if (permission.coreReady) { if (fa) "دسترسی‌های اصلی فعال‌اند" else "Core permissions active" }
                            else { if (fa) "بررسی دسترسی‌های سیستم" else "Review system permissions" },
                        active = permission.coreReady, onClick = { onNavigate(DynovaScreen.PERMISSIONS) })
                    DynovaDivider()
                    DynovaSettingRow(icon = DynovaIcons.Diagnostics,
                        title = if (fa) "عیب‌یابی و وضعیت سرویس‌ها" else "Diagnostics & service health",
                        subtitle = if (fa) "نشست‌های موسیقی: ${health.activeMediaSessionCount}" else "Media sessions: ${health.activeMediaSessionCount}",
                        onClick = { onNavigate(DynovaScreen.DIAGNOSTICS) })
                }
            }
        }
        item(key = "home_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (fa) "شروع سریع" else "QUICK START")
                GlassCard {
                    DynovaSettingRow(icon = DynovaIcons.Layers, title = if (fa) "فعالیت‌ها و پنل‌ها" else "Activities & panels",
                        subtitle = if (fa) "ظاهر و حرکت اختصاصی هر فعالیت" else "Distinct style and motion for each activity",
                        onClick = { onNavigate(DynovaScreen.ACTIVITIES) })
                    DynovaDivider()
                    DynovaSettingRow(icon = DynovaIcons.Shield, title = if (fa) "دسترسی‌ها" else "Permissions",
                        subtitle = if (fa) "نمایش، اعلان و تماس" else "Display, notifications and calls",
                        onClick = { onNavigate(DynovaScreen.PERMISSIONS) })
                }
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
                DynovaSectionHeader(title = if (fa) "جزیره" else "ISLAND")
                GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Island, accent = DynovaPreviewAccents.Music, title = if (fa) "جزیرهٔ تیتانیوم" else "Titanium Island",
                    subtitle = if (fa) "حالت مستقل و تنظیمات اختصاصی" else "Independent mode & controls",
                    onClick = { onNavigate(DynovaScreen.TITANIUM) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Layers, accent = DynovaPreviewAccents.Privacy, title = if (fa) "امکانات تازهٔ جزیرهٔ قبلی" else "Original island additions",
                    subtitle = if (fa) "پنل جمع‌وجور و گزینه‌های تیتانیوم" else "Compact panel and Titanium-inspired options",
                    onClick = { onNavigate(DynovaScreen.LEGACY_ADDITIONS) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Layers, accent = DynovaPreviewAccents.Rose, title = if (fa) "نمایه‌های ذخیره‌شده" else "Saved island profiles",
                    subtitle = if (fa) "ذخیره و بازیابی شخصی‌سازی جزیره" else "Save and restore island customization",
                    onClick = { onNavigate(DynovaScreen.PROFILES) })
                }
            }
        }
        item(key = "settings_look_sound") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (fa) "ظاهر و صدا" else "LOOK & SOUND")
                GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Appearance, accent = DynovaPreviewAccents.Rose, title = if (fa) "ظاهر و زبان" else "Appearance & language",
                    subtitle = if (fa) "تم، شیشه و زبان برنامه" else "Theme, glass and language", onClick = { onNavigate(DynovaScreen.APPEARANCE) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.MusicNote, accent = DynovaPreviewAccents.Music, title = if (fa) "موسیقی" else "Music",
                    subtitle = if (fa) "پخش‌کننده و جلوه‌ها" else "Player and effects", onClick = { onNavigate(DynovaScreen.MUSIC) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Bell, accent = DynovaPreviewAccents.Alert, title = if (fa) "اعلان‌ها" else "Notifications",
                    subtitle = if (fa) "حریم خصوصی، برنامه‌ها و پاسخ" else "Privacy, apps and replies", onClick = { onNavigate(DynovaScreen.NOTIFICATIONS) })
                }
            }
        }
        item(key = "settings_privacy_control") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (fa) "حریم و کنترل" else "PRIVACY & CONTROL")
                GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Move, accent = DynovaPreviewAccents.Privacy, title = if (fa) "جایگاه و ژست‌ها" else "Position & gestures",
                    subtitle = if (fa) "تنظیمات پیشرفتهٔ جزیره" else "Advanced island controls", onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Shield, accent = DynovaPreviewAccents.Privacy, title = if (fa) "دسترسی‌ها" else "Permissions",
                    subtitle = if (fa) "نمایش، اعلان‌ها و تماس" else "Display, notifications and calls", onClick = { onNavigate(DynovaScreen.PERMISSIONS) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.TestLab, accent = DynovaPreviewAccents.Call, title = if (fa) "عیب‌یابی" else "Diagnostics",
                    subtitle = if (fa) "وضعیت سرویس و راهنما" else "Service status and help", onClick = { onNavigate(DynovaScreen.DIAGNOSTICS) })
                }
            }
        }
    }
}
