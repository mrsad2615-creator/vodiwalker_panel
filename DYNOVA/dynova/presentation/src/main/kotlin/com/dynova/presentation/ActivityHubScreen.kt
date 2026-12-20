package com.dynova.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaIcons
import kotlinx.coroutines.launch
import com.dynova.designsystem.DynovaTextField
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassChip
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.GlassHeroCard
import com.dynova.designsystem.GlassCard
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.TimerMode
import com.dynova.domain.model.isTimerModeEnabled
import com.dynova.overlay.TestScenario

private data class HubTimerPreset(val durationMs: Long, val face: String, val label: String, val detail: String)

@Composable
internal fun ActivityHubScreen(
    deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit, onOpenTitanium: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val coordinator = deps.coordinator
    val settings by coordinator.settingsRepository.settings.collectAsStateWithLifecycle()
    val active by coordinator.timerEngine.activeTimer.collectAsStateWithLifecycle()
    val colors = DynovaTheme.colors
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
        TestScenario.MUSIC to text("موسیقی", "Music"), TestScenario.INCOMING_CALL to text("تماس", "Call"),
        TestScenario.NOTIFICATION to text("اعلان", "Notification"), TestScenario.TIMER to text("تایمر", "Timer"),
        TestScenario.CHARGING to text("شارژ", "Charging"), TestScenario.HEADPHONES to text("اتصال", "Headphones"),
        TestScenario.VOLUME_HUD to text("ولوم", "Volume"), TestScenario.FOCUS_DND to text("تمرکز سیستم", "System focus"),
        TestScenario.RINGER_SILENT to text("زنگ", "Ringer"), TestScenario.FLASHLIGHT to text("چراغ‌قوه", "Torch")
    )
    DynovaPageColumn(title = text("مرکز فعالیت‌ها", "Activity hub"), subtitle = text("ابزارها و پیش‌نمایش‌ها", "Tools and previews"), bottomInset = bottomInset, onBack = onBack) {
        item(key = "island_mode") {
            GlassHeroCard {
                DynovaSettingRow(icon = DynovaIcons.Island, title = text("جزیرهٔ تیتانیوم", "Titanium island"),
                    subtitle = text("خاموش: جزیرهٔ اصلی. تنظیمات هر حالت حفظ می‌شوند.", "Off: standard island. Both modes keep their settings."),
                    active = settings.titanium.enabled, trailing = {
                        DynovaToggle(settings.titanium.enabled, { enabled ->
                            scope.launch {
                                coordinator.settingsRepository.update { current ->
                                    current.copy(titanium = current.titanium.copy(enabled = enabled).sanitized())
                                }
                            }
                        })
                    })
                if (settings.titanium.enabled) GlassButton(
                    text = text("تنظیمات تیتانیوم", "Titanium settings"), icon = DynovaIcons.Sliders,
                    modifier = Modifier.fillMaxWidth(), onClick = onOpenTitanium
                )
            }
        }
        item(key = "live_tools") {
            GlassHeroCard {
                DynovaText(text("ابزارهای زنده", "Live tools"), style = DynovaTheme.typography.title, color = colors.textHeadline)
                if (!countdown || !stopwatch) DynovaText(text("ابزارهای غیرفعال از سیاست جزیره پیروی می‌کنند.", "Unavailable tools follow the island settings."), style = DynovaTheme.typography.caption, color = colors.textSecondary)
                if (active != null) {
                    DynovaText(active?.label ?: text("زمان‌سنج جاری", "Current time tool"), style = DynovaTheme.typography.body, color = colors.textHeadline)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(text = if (active?.isFinished == true) text("تأیید", "Done") else if (active?.isRunning == true) text("مکث", "Pause") else text("ادامه", "Resume"), modifier = Modifier.weight(1f), onClick = { coordinator.timerEngine.pauseOrResume() })
                        GlassButton(text = text("پایان", "Stop"), modifier = Modifier.weight(1f), onClick = { coordinator.timerEngine.stopAndClear() })
                    }
                }
                if (active != null) DynovaText(text("برای شروع ابزار دیگری، ابتدا زمان‌سنج فعلی را پایان بده.",
                    "Stop the current tool before starting another."), style = DynovaTheme.typography.caption, color = colors.textSecondary)
                presets.chunked(2).forEach { pair ->
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { preset ->
                            val mode = if (preset.durationMs > 0) TimerMode.COUNTDOWN else TimerMode.STOPWATCH
                            val allowed = if (mode == TimerMode.COUNTDOWN) countdown else stopwatch
                            val start: (() -> Unit)? = if (allowed && active == null) ({
                                if (coordinator.timerEngine.activeTimer.value == null && coordinator.settingsRepository.settings.value.isTimerModeEnabled(mode)) {
                                    if (mode == TimerMode.COUNTDOWN) coordinator.onStartInstantTimer(preset.durationMs, preset.label)
                                    else coordinator.onStartInstantStopwatch(null)
                                }
                            }) else null
                            val card = Modifier.weight(1f).testTag("hub_timer_${preset.durationMs}")
                            GlassCard(modifier = if (start == null) card.semantics { disabled() } else card,
                                contentPadding = PaddingValues(12.dp), onClick = start) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    DynovaText(preset.face, style = DynovaTheme.typography.title, color = colors.textHeadline)
                                    DynovaText(preset.label, style = DynovaTheme.typography.label, color = colors.textHeadline)
                                    DynovaText(if (allowed) preset.detail else text("در تنظیمات جزیره غیرفعال است", "Disabled in island settings"),
                                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "custom_countdown") {
            GlassHeroCard {
                DynovaText(text("تایمر سفارشی", "Custom timer"), style = DynovaTheme.typography.title, color = colors.textHeadline)
                DynovaTextField(label, { label = it.take(40) }, text("نام (اختیاری)", "Name (optional)"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val minuteLabel = text("دقیقه", "Minutes")
                    val secondLabel = text("ثانیه", "Seconds")
                    HubTimeField(minutesText, minuteLabel, Modifier.weight(1f)) { minutesText = it }
                    HubTimeField(secondsText, secondLabel, Modifier.weight(1f)) { secondsText = it }
                }
                val help = when {
                    !countdown -> text("تایمر در تنظیمات جزیره غیرفعال است", "Countdown is disabled in island settings")
                    active != null -> text("ابتدا زمان‌سنج جاری را پایان دهید", "Stop the current timer or stopwatch first")
                    duration == 0L -> text("زمانی از ۱ ثانیه تا ۵۹:۵۹ وارد کنید", "Enter a duration between 1 second and 59:59")
                    else -> text("بازه: ۰۰:۰۱ تا ۵۹:۵۹", "Range: 00:01 to 59:59")
                }
                DynovaText(help, style = DynovaTheme.typography.caption, color = colors.textSecondary)
                GlassButton(text = text("شروع شمارش", "Start countdown"), enabled = countdown && active == null && duration > 0L, modifier = Modifier.fillMaxWidth(), onClick = {
                    if (duration > 0L && coordinator.timerEngine.activeTimer.value == null && coordinator.settingsRepository.settings.value.isTimerModeEnabled(TimerMode.COUNTDOWN)) coordinator.onStartInstantTimer(duration, label.trim().ifBlank { text("تایمر سفارشی", "Custom timer") })
                })
            }
        }
        item(key = "island_stage") {
            ActivityHubIslandStage(deps, scenes)
        }
    }
}

@Composable
private fun HubTimeField(value: String, label: String, modifier: Modifier, onValueChange: (String) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DynovaText(label, style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
        DynovaTextField(value, { onValueChange(it.filter(Char::isDigit).take(2)) }, "00",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), inputLabel = label)
    }
}

@Composable
private fun ActivityHubIslandStage(deps: DynovaAppDependencies, scenes: List<Pair<TestScenario, String>>) {
    val coordinator = deps.coordinator
    val settings by coordinator.settingsRepository.settings.collectAsStateWithLifecycle()
    val preview by coordinator.activeTestScenario.collectAsStateWithLifecycle()
    val presentation by coordinator.presentation.collectAsStateWithLifecycle()
    val quick by coordinator.quickActionState.collectAsStateWithLifecycle()
    val screenInteractive by coordinator.batteryMonitor.isScreenInteractive.collectAsStateWithLifecycle()
    val fa = DynovaTheme.isPersian
    val colors = DynovaTheme.colors
    val expanded = presentation.displayState == IslandDisplayState.EXPANDED || presentation.displayState == IslandDisplayState.INTERACTIVE
    GlassHeroCard {
        DynovaText(if (fa) "جزیره در برنامه" else "Island in the app",
            style = DynovaTheme.typography.title, color = colors.textHeadline)
        DynovaText(
            if (presentation.isTestModeActive) {
                if (fa) "فعالیت نمایشی" else "Simulated activity"
            } else if (preview != null) {
                if (fa) "فعالیت زنده در اولویت است" else "A live activity takes priority"
            } else {
                if (fa) "نمای زنده؛ برای دیدن پنل‌ها یک نمونه انتخاب کنید." else "Live view. Choose a sample to inspect a panel."
            }, style = DynovaTheme.typography.caption, color = colors.textSecondary)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("hub_scenario_picker"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            scenes.forEach { (scene, label) ->
                GlassChip(label = label, selected = preview == scene,
                    onClick = { coordinator.previewTestScenario(scene, IslandVisualSize.LARGE) })
            }
        }
        EmbeddedIslandStage(coordinator, presentation, settings, quick, screenInteractive)
        if (preview != null || presentation.primaryActivity != null) {
            DynovaSegmentedControl(
                options = if (fa) listOf("خلاصه", "پنل فعالیت") else listOf("Summary", "Activity panel"),
                selectedIndex = if (expanded) 1 else 0,
                onSelect = { index -> coordinator.setDisplayState(if (index == 1) IslandDisplayState.EXPANDED else IslandDisplayState.COMPACT) }
            )
        }
        if (preview != null) GlassButton(text = if (fa) "پایان پیش‌نمایش" else "End preview",
            modifier = Modifier.fillMaxWidth(), onClick = coordinator::stopTestMode)
    }
}
