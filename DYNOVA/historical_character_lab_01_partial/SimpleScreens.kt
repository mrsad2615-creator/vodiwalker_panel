package com.dynova.presentation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaDivider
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
import com.dynova.overlay.PixelCompanion
import com.dynova.overlay.PixelMood
import com.dynova.overlay.pixelMood
import kotlinx.coroutines.launch

/** A short, task-oriented home; specialised controls live one level deeper. */
@Composable
internal fun SimpleHomeScreen(deps: DynovaAppDependencies, bottomInset: Dp,
    onNavigate: (DynovaScreen) -> Unit, onToggleMaster: (Boolean) -> Unit) {
    val coord = deps.coordinator
    val settings by coord.settingsRepository.settings.collectAsState()
    val storageStatus by coord.settingsRepository.settingsStorageStatus.collectAsState()
    val presentation by coord.presentation.collectAsState()
    val attachedEngine by DynovaOverlayRuntime.activeEngine.collectAsState()
    val superFailed by DynovaOverlayRuntime.superWindowFailed.collectAsState()
    val permission by deps.permissionRepository.permissions.collectAsState()
    val qa by coord.quickActionState.collectAsState()
    val screenOn by coord.batteryMonitor.isScreenInteractive.collectAsState()
    val test by coord.activeTestScenario.collectAsState()
    val colors = DynovaTheme.colors
    val fa = DynovaTheme.isPersian
    val scope = rememberCoroutineScope()
    var dancePreview by remember { mutableStateOf(false) }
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
                DynovaLiveIdentity(activity = presentation.primaryActivity, enabled = settings.islandEnabled,
                    attached = attachedEngine != ActiveOverlayEngine.NONE, permissionReady = permission.anyOverlayReady,
                    hidden = settings.temporarilyHidden || settings.movieModeActive() ||
                        (settings.titanium.enabled && settings.titanium.hideInLandscape &&
                            LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE),
                    isSample = presentation.isTestModeActive, animate = screenOn)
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
        item(key = "character_lab") {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PixelCompanion(modifier = Modifier.size(width = 116.dp, height = 200.dp),
                        mood = if (dancePreview) PixelMood.MUSIC else pixelMood(presentation.primaryActivity),
                        animate = screenOn && !settings.batterySaverMode && !DynovaTheme.motion.batterySaverActive &&
                            android.animation.ValueAnimator.areAnimatorsEnabled())
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DynovaText(if (fa) "همراه پیکسلی" else "Pixel companion", style = DynovaTheme.typography.title, color = colors.textHeadline)
                        DynovaText(if (fa) "با پخش موسیقی حرکت می‌کند؛ حرکت با ضرب واقعی صدا همگام نیست." else "Moves while music plays; motion is not synchronized to the audio beat.",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        GlassButton(text = if (dancePreview) { if (fa) "پایان نمونه" else "Stop demo" } else { if (fa) "نمونهٔ رقص" else "Dance demo" },
                            onClick = { dancePreview = !dancePreview }, modifier = Modifier.fillMaxWidth())
                    }
                }
                Spacer(Modifier.height(12.dp))
                DynovaText(when {
                    settings.autoHideWhenIdle -> if (fa) "برای نمایش همراه در بیکاری، مخفی‌سازی خودکار را خاموش کنید." else "Turn off auto-hide to show the companion while idle."
                    settings.showClockWhenIdle -> if (fa) "ساعت بیکاری جای همراه را گرفته است؛ در تنظیمات آن را خاموش کنید." else "The idle clock replaces the companion; turn it off in settings."
                    else -> if (fa) "نمایش در بیکاری روشن است؛ دسترسی شناور و کلید جزیره لازم‌اند." else "Idle display is on; overlay access and the island switch are required."
                }, style = DynovaTheme.typography.caption, color = colors.textSecondary)
                Spacer(Modifier.height(8.dp))
                GlassButton(text = if (settings.autoHideWhenIdle) { if (fa) "نمایش همراه در بیکاری" else "Show companion while idle" } else { if (fa) "مخفی‌سازی در بیکاری" else "Hide while idle" },
                    onClick = { scope.launch { coord.settingsRepository.update { it.copy(autoHideWhenIdle = !it.autoHideWhenIdle) } } }, modifier = Modifier.fillMaxWidth())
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
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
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
    }
}

@Composable
internal fun SimpleSettingsScreen(bottomInset: Dp, onNavigate: (DynovaScreen) -> Unit) {
    val fa = DynovaTheme.isPersian
    DynovaPageColumn(title = if (fa) "تنظیمات" else "Settings",
        subtitle = if (fa) "هر بخش در جای خودش" else "Everything in its place", bottomInset = bottomInset) {
        item(key = "settings_sections") {
            GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Island, title = if (fa) "جزیرهٔ تیتانیوم" else "Titanium Island",
                    subtitle = if (fa) "حالت مستقل و تنظیمات اختصاصی" else "Independent mode & controls",
                    onClick = { onNavigate(DynovaScreen.TITANIUM) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Layers, title = if (fa) "امکانات تازهٔ جزیرهٔ قبلی" else "Original island additions",
                    subtitle = if (fa) "پنل جمع‌وجور و گزینه‌های تیتانیوم" else "Compact panel and Titanium-inspired options",
                    onClick = { onNavigate(DynovaScreen.LEGACY_ADDITIONS) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Layers, title = if (fa) "نمایه‌های ذخیره‌شده" else "Saved island profiles",
                    subtitle = if (fa) "ذخیره و بازیابی شخصی‌سازی جزیره" else "Save and restore island customization",
                    onClick = { onNavigate(DynovaScreen.PROFILES) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Appearance, title = if (fa) "ظاهر و زبان" else "Appearance & language",
                    subtitle = if (fa) "تم، شیشه و زبان برنامه" else "Theme, glass and language", onClick = { onNavigate(DynovaScreen.APPEARANCE) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.MusicNote, title = if (fa) "موسیقی" else "Music",
                    subtitle = if (fa) "پخش‌کننده و جلوه‌ها" else "Player and effects", onClick = { onNavigate(DynovaScreen.MUSIC) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Bell, title = if (fa) "اعلان‌ها" else "Notifications",
                    subtitle = if (fa) "حریم خصوصی، برنامه‌ها و پاسخ" else "Privacy, apps and replies", onClick = { onNavigate(DynovaScreen.NOTIFICATIONS) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Move, title = if (fa) "جایگاه و ژست‌ها" else "Position & gestures",
                    subtitle = if (fa) "تنظیمات پیشرفتهٔ جزیره" else "Advanced island controls", onClick = { onNavigate(DynovaScreen.CUSTOMIZATION) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Shield, title = if (fa) "دسترسی‌ها" else "Permissions",
                    subtitle = if (fa) "نمایش، اعلان‌ها و تماس" else "Display, notifications and calls", onClick = { onNavigate(DynovaScreen.PERMISSIONS) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.TestLab, title = if (fa) "عیب‌یابی" else "Diagnostics",
                    subtitle = if (fa) "وضعیت سرویس و راهنما" else "Service status and help", onClick = { onNavigate(DynovaScreen.DIAGNOSTICS) })
            }
        }
    }
}
