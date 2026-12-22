package com.dynova.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynova.designsystem.DynovaAngledBrush
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaSpacing
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.dynovaPressable
import com.dynova.designsystem.ink
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.TimerMode
import com.dynova.domain.model.isTimerModeEnabled
import com.dynova.overlay.TestScenario
import kotlinx.coroutines.launch

private data class HubTimerPreset(val durationMs: Long, val face: String, val label: String, val detail: String)

@Composable
internal fun ActivityHubScreen(
    deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit, onOpenTitanium: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val coordinator = deps.coordinator
    val settings by coordinator.settingsRepository.settings.collectAsStateWithLifecycle()
    val active by coordinator.timerEngine.activeTimer.collectAsStateWithLifecycle()
    val fa = DynovaTheme.isPersian
    fun text(persian: String, english: String) = if (fa) persian else english
    val countdown = settings.isTimerModeEnabled(TimerMode.COUNTDOWN)
    val stopwatch = settings.isTimerModeEnabled(TimerMode.STOPWATCH)
    var label by rememberSaveable { mutableStateOf("") }
    var minutesText by rememberSaveable { mutableStateOf("5") }
    var secondsText by rememberSaveable { mutableStateOf("0") }
    fun parseDigits(input: String): Int? = input.mapNotNull(Char::digitToIntOrNull).joinToString("").toIntOrNull()
    val minutes = parseDigits(minutesText)
    val seconds = parseDigits(secondsText)
    val duration = if (minutes != null && seconds != null && minutes in 0..59 && seconds in 0..59) (minutes * 60L + seconds) * 1000 else 0L
    val presets = listOf(
        HubTimerPreset(1_500_000L, "25:00", text("جلسه تمرکز", "Focus session"), text("۲۵ دقیقه شمارش معکوس", "25-minute countdown")),
        HubTimerPreset(300_000L, "05:00", text("وقفه کوتاه", "Short break"), text("۵ دقیقه شمارش معکوس", "5-minute countdown")),
        HubTimerPreset(180_000L, "03:00", text("دم‌آوری", "Brew timer"), text("۳ دقیقه شمارش معکوس", "3-minute countdown")),
        HubTimerPreset(0L, "00:00", text("کرنومتر", "Stopwatch"), text("اندازه‌گیری زمان سپری‌شده", "Measure elapsed time"))
    )
    val scenes = listOf(
        HubScene(TestScenario.MUSIC, text("موسیقی", "Music"), DynovaIcons.MusicNote),
        HubScene(TestScenario.INCOMING_CALL, text("تماس ورودی", "Incoming call"), DynovaIcons.Phone),
        HubScene(TestScenario.TIMER, text("تایمر", "Timer"), DynovaIcons.Timer),
        HubScene(TestScenario.NOTIFICATION, text("اعلان", "Notification"), DynovaIcons.Bell),
        HubScene(TestScenario.HEADPHONES, text("اتصال دستگاه", "Accessory link"), DynovaIcons.Headphones),
        HubScene(TestScenario.FLASHLIGHT, text("چراغ‌قوه", "Torch"), DynovaIcons.Flashlight),
        HubScene(TestScenario.CHARGING, text("شارژ", "Charging"), DynovaIcons.Battery),
        HubScene(TestScenario.VOLUME_HUD, text("ولوم", "Volume"), DynovaIcons.Volume),
        HubScene(TestScenario.FOCUS_DND, text("تمرکز سیستم", "System focus"), DynovaIcons.FocusMoon),
        HubScene(TestScenario.RINGER_SILENT, text("زنگ بی‌صدا", "Silent ringer"), DynovaIcons.Vibrate)
    )
    val ink = DynovaTheme.ink
    val page = remember(ink) { DynovaAngledBrush(155f, 0f to ink.cardTop, 0.65f to ink.cardBottom, 1f to ink.cardBottom) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(bottom = bottomInset)
            .clip(RoundedCornerShape(16.dp)).background(page),
        contentPadding = PaddingValues(DynovaSpacing.Space16),
        verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)
    ) {
        item(key = "page_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioKey(text("بازگشت به خانه", "Back to home"), radius = 9.dp, onClick = onBack)
                DynovaText(text("مرکز فعالیت‌ها", "Activity hub"), Modifier.semantics { heading() },
                    style = DynovaTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold), color = ink.text)
                DynovaText(text("ابزارهای قابل اجرا و سناریوهای پیش‌نمایش، جدا از هم.", "Start live tools or explore clearly labeled previews."),
                    style = DynovaTheme.typography.body, color = ink.textSoft)
            }
        }
        item(key = "island_mode") {
            StudioPanel {
                val modeLabel = text("جزیرهٔ تیتانیوم", "Titanium island")
                val setMode: (Boolean) -> Unit = { enabled ->
                    scope.launch {
                        coordinator.settingsRepository.update { current ->
                            current.copy(titanium = current.titanium.copy(enabled = enabled).sanitized())
                        }
                    }
                }
                val shape = RoundedCornerShape(9.dp)
                Row(Modifier.fillMaxWidth().clip(shape).background(ink.key).border(1.dp, ink.fieldBorder, shape).padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    DynovaText(modeLabel, Modifier.weight(1f), style = DynovaTheme.typography.label.copy(fontWeight = FontWeight.Normal), color = ink.text)
                    DynovaToggle(settings.titanium.enabled, setMode, modifier = Modifier.semantics { contentDescription = modeLabel })
                }
                DynovaText(if (settings.titanium.enabled) text("تیتانیوم فعال است", "Titanium is active") else text("جزیره استاندارد", "Standard island"),
                    style = DynovaTheme.typography.body.copy(fontWeight = FontWeight.Bold), color = ink.text)
                if (settings.titanium.enabled) StudioKey(text("تنظیمات تیتانیوم", "Titanium settings"),
                    Modifier.fillMaxWidth(), radius = 9.dp, onClick = onOpenTitanium)
            }
        }
        item(key = "live_tools") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)) {
                val running = active
                if (running != null) StudioPanel {
                    DynovaText(running.label ?: text("زمان‌سنج جاری", "Current time tool"),
                        style = DynovaTheme.typography.body.copy(fontWeight = FontWeight.Bold), color = ink.text)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioKey(when {
                            running.isFinished -> text("تأیید", "Done")
                            running.isRunning -> text("مکث", "Pause")
                            else -> text("ادامه", "Resume")
                        }, Modifier.weight(1f), radius = 9.dp) { coordinator.timerEngine.pauseOrResume() }
                        StudioKey(text("پایان", "Stop"), Modifier.weight(1f), radius = 9.dp) { coordinator.timerEngine.stopAndClear() }
                    }
                }
                StudioHeading(text("ابزارهای قابل اجرا", "Live tools"))
                if (!countdown || !stopwatch) StudioNote(text("ابزارهای غیرفعال از سیاست جزیره پیروی می‌کنند.", "Unavailable tools follow the island settings."))
                StudioGrid(presets, columns = 2, gap = 8.dp) { preset, cell ->
                    val mode = if (preset.durationMs > 0) TimerMode.COUNTDOWN else TimerMode.STOPWATCH
                    val allowed = if (mode == TimerMode.COUNTDOWN) countdown else stopwatch
                    HubTimerCard(preset, allowed, enabled = allowed && active == null, disabledText = text("در تنظیمات جزیره غیرفعال است", "Disabled in island settings"),
                        modifier = cell.testTag("hub_timer_${preset.durationMs}")) {
                        if (coordinator.timerEngine.activeTimer.value == null && coordinator.settingsRepository.settings.value.isTimerModeEnabled(mode)) {
                            if (mode == TimerMode.COUNTDOWN) coordinator.onStartInstantTimer(preset.durationMs, preset.label)
                            else coordinator.onStartInstantStopwatch(null)
                        }
                    }
                }
                if (running != null) StudioNote(text("برای شروع ابزار دیگری، ابتدا زمان‌سنج فعلی را پایان بده.", "Stop the current tool before starting another."))
            }
        }
        item(key = "custom_countdown") {
            StudioPanel {
                StudioHeading(text("تایمر سفارشی", "Custom timer"))
                StudioField(text("نام تایمر (اختیاری)", "Timer name (optional)"), label, { label = it.take(40) })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val digits = KeyboardOptions(keyboardType = KeyboardType.Number)
                    fun clean(input: String) = input.filter(Char::isDigit).take(2)
                    StudioField(text("دقیقه", "Minutes"), minutesText, { minutesText = clean(it) }, Modifier.weight(1f), digits)
                    StudioField(text("ثانیه", "Seconds"), secondsText, { secondsText = clean(it) }, Modifier.weight(1f), digits)
                }
                // The web form fails silently; say what is missing instead.
                val help = when {
                    !countdown -> text("تایمر در تنظیمات جزیره غیرفعال است", "Countdown is disabled in island settings")
                    active != null -> text("ابتدا زمان‌سنج جاری را پایان دهید", "Stop the current timer or stopwatch first")
                    duration == 0L -> text("زمانی از ۱ ثانیه تا ۵۹:۵۹ وارد کنید", "Enter a duration between 1 second and 59:59")
                    else -> null
                }
                if (help != null) StudioNote(help)
                StudioKey(text("شروع شمارش", "Start countdown"), Modifier.fillMaxWidth(),
                    enabled = countdown && active == null && duration > 0L, radius = 9.dp) {
                    if (duration > 0L && coordinator.timerEngine.activeTimer.value == null && coordinator.settingsRepository.settings.value.isTimerModeEnabled(TimerMode.COUNTDOWN)) {
                        coordinator.onStartInstantTimer(duration, label.trim().ifBlank { text("تایمر سفارشی", "Custom timer") })
                    }
                }
            }
        }
        item(key = "island_stage") {
            ActivityHubScenarios(deps, scenes)
        }
    }
}

private class HubScene(val scenario: TestScenario, val label: String, val icon: ImageVector)

@Composable
private fun HubTimerCard(preset: HubTimerPreset, allowed: Boolean, enabled: Boolean, disabledText: String, modifier: Modifier, onStart: () -> Unit) {
    val ink = DynovaTheme.ink
    val shape = RoundedCornerShape(9.dp)
    Column(
        modifier.alpha(if (enabled) 1f else 0.55f).clip(shape).background(ink.key).border(1.dp, ink.fieldBorder, shape)
            .dynovaPressable(enabled = enabled, onClick = onStart).padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        DynovaText(preset.face, style = DynovaTheme.typography.titleTabular.copy(fontSize = 24.sp, lineHeight = 29.sp), color = ink.text, maxLines = 1)
        DynovaText(preset.label, style = DynovaTheme.typography.label.copy(fontWeight = FontWeight.Bold), color = ink.text, maxLines = 2)
        StudioNote(if (allowed) preset.detail else disabledText)
    }
}

/** Scenario keys, then the panel they open. The floating island may be off or lack access, so the page shows its own copy. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ActivityHubScenarios(deps: DynovaAppDependencies, scenes: List<HubScene>) {
    val coordinator = deps.coordinator
    val settings by coordinator.settingsRepository.settings.collectAsStateWithLifecycle()
    val preview by coordinator.activeTestScenario.collectAsStateWithLifecycle()
    val presentation by coordinator.presentation.collectAsStateWithLifecycle()
    val quick by coordinator.quickActionState.collectAsStateWithLifecycle()
    val screenInteractive by coordinator.batteryMonitor.isScreenInteractive.collectAsStateWithLifecycle()
    val fa = DynovaTheme.isPersian
    val ink = DynovaTheme.ink
    val shape = RoundedCornerShape(9.dp)
    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)) {
        StudioHeading(if (fa) "سناریوهای شبیه‌سازی‌شده" else "Simulated scenarios")
        StudioGrid(scenes, columns = 3, gap = 7.dp, modifier = Modifier.testTag("hub_scenario_picker")) { scene, cell ->
            Row(
                cell.heightIn(min = 54.dp).clip(shape).background(if (preview == scene.scenario) ink.keySelected else ink.scene)
                    .border(1.dp, if (preview == scene.scenario) ink.keyBorderSelected else ink.keyBorder, shape)
                    .semantics { selected = preview == scene.scenario }
                    .dynovaPressable(onClick = { coordinator.previewTestScenario(scene.scenario, IslandVisualSize.LARGE) })
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                DynovaIcon(scene.icon, contentDescription = null, size = 18.dp, tint = ink.text)
                // The web breaks "Notification" mid-word here; a slightly tighter face keeps it whole.
                DynovaText(scene.label, style = DynovaTheme.typography.caption.copy(fontWeight = FontWeight.Normal, letterSpacing = 0.sp, lineHeight = 16.sp),
                    color = ink.text, maxLines = 2)
            }
        }
        if (preview != null) {
            val stage = remember { BringIntoViewRequester() }
            LaunchedEffect(preview) { stage.bringIntoView() }
            Column(Modifier.bringIntoViewRequester(stage), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                StudioNote(if (presentation.isTestModeActive) {
                    if (fa) "فعالیت نمایشی" else "Simulated activity"
                } else {
                    if (fa) "فعالیت زنده در اولویت است" else "A live activity takes priority"
                })
                EmbeddedIslandStage(coordinator, presentation, settings, quick, screenInteractive)
                val expanded = presentation.displayState == IslandDisplayState.EXPANDED || presentation.displayState == IslandDisplayState.INTERACTIVE
                StudioKeyRow {
                    StudioKey(if (fa) "کپسول" else "Capsule", selected = !expanded, radius = 9.dp) { coordinator.setDisplayState(IslandDisplayState.COMPACT) }
                    StudioKey(if (fa) "پنل باز" else "Open panel", selected = expanded, radius = 9.dp) { coordinator.setDisplayState(IslandDisplayState.EXPANDED) }
                    StudioKey(if (fa) "پایان پیش‌نمایش" else "End preview", radius = 9.dp, onClick = coordinator::stopTestMode)
                }
            }
        }
    }
}
