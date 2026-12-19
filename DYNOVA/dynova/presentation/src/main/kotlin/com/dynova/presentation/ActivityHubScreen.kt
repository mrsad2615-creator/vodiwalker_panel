package com.dynova.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.dynova.designsystem.GlassHeroCard
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.TimerMode
import com.dynova.domain.model.isTimerModeEnabled
import com.dynova.overlay.TestScenario

@Composable
internal fun ActivityHubScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val coordinator = deps.coordinator
    val settings by coordinator.settingsRepository.settings.collectAsStateWithLifecycle()
    val active by coordinator.timerEngine.activeTimer.collectAsStateWithLifecycle()
    val preview by coordinator.activeTestScenario.collectAsStateWithLifecycle()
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
    val presets = listOf(25 to text("تمرکز", "Focus"), 5 to text("وقفه", "Break"), 3 to text("دم‌آوری", "Brew"))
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
                presets.forEach { (minutes, label) ->
                    GlassButton(text = text("$label · $minutes دقیقه", "$label · $minutes min"), enabled = countdown && active == null, modifier = Modifier.fillMaxWidth(), onClick = {
                        if (coordinator.timerEngine.activeTimer.value == null && coordinator.settingsRepository.settings.value.isTimerModeEnabled(TimerMode.COUNTDOWN)) coordinator.onStartInstantTimer(minutes * 60_000L, label)
                    })
                }
                GlassButton(text = text("کرنومتر", "Stopwatch"), enabled = stopwatch && active == null, modifier = Modifier.fillMaxWidth(), onClick = {
                    if (coordinator.timerEngine.activeTimer.value == null && coordinator.settingsRepository.settings.value.isTimerModeEnabled(TimerMode.STOPWATCH)) coordinator.onStartInstantStopwatch(null)
                })
            }
        }
        item(key = "custom_countdown") {
            GlassHeroCard {
                DynovaText(text("تایمر سفارشی", "Custom timer"), style = DynovaTheme.typography.title, color = colors.textHeadline)
                DynovaTextField(label, { label = it.take(40) }, text("نام (اختیاری)", "Name (optional)"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DynovaTextField(minutesText, { minutesText = it.filter(Char::isDigit).take(2) }, text("دقیقه", "Minutes"), Modifier.weight(1f))
                    DynovaTextField(secondsText, { secondsText = it.filter(Char::isDigit).take(2) }, text("ثانیه", "Seconds"), Modifier.weight(1f))
                }
                DynovaText(text("بازه: ۰۰:۰۱ تا ۵۹:۵۹", "Range: 00:01 to 59:59"), style = DynovaTheme.typography.caption, color = colors.textSecondary)
                GlassButton(text = text("شروع شمارش", "Start countdown"), enabled = countdown && active == null && duration > 0L, modifier = Modifier.fillMaxWidth(), onClick = {
                    if (duration > 0L && coordinator.timerEngine.activeTimer.value == null && coordinator.settingsRepository.settings.value.isTimerModeEnabled(TimerMode.COUNTDOWN)) coordinator.onStartInstantTimer(duration, label.trim().ifBlank { text("تایمر سفارشی", "Custom timer") })
                })
            }
        }
        item(key = "scenes") {
            GlassHeroCard {
                DynovaText(text("سناریوهای شبیه‌سازی‌شده", "Simulated scenarios"), style = DynovaTheme.typography.title, color = colors.textHeadline)
                DynovaText(text("برای دیدن پنل‌ها؛ بدون اجرای عمل سخت‌افزاری.", "Inspect panels without invoking hardware actions."), style = DynovaTheme.typography.caption, color = colors.textSecondary)
                scenes.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (scene, label) ->
                            GlassButton(text = label, primary = preview == scene, modifier = Modifier.weight(1f), onClick = { coordinator.previewTestScenario(scene, IslandVisualSize.LARGE) })
                        }
                    }
                }
                if (preview != null) GlassButton(text = text("پایان پیش‌نمایش", "End preview"), modifier = Modifier.fillMaxWidth(), onClick = coordinator::stopTestMode)
            }
        }
    }
}
