package com.dynova.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.*
import com.dynova.domain.model.LegacyIslandAdditions
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun LegacyAdditionsScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val repo = deps.coordinator.settingsRepository
    val settings by repo.settings.collectAsState()
    val value = settings.legacyAdditions
    val fa = DynovaTheme.isPersian
    val scope = rememberCoroutineScope()
    fun change(block: (LegacyIslandAdditions) -> LegacyIslandAdditions) {
        scope.launch { repo.update { it.copy(legacyAdditions = block(it.legacyAdditions)) } }
    }
    DynovaPageColumn(title = if (fa) "امکانات جزیرهٔ قبلی" else "Original island additions",
        subtitle = if (fa) "امکانات تازه بدون حذف طرح و تنظیمات قبلی" else "Additions without removing the original design", bottomInset = bottomInset, onBack = onBack) {
        item(key = "compatibility_summary") {
            // Reference counts seven switchable groups, with lighting and motion each counting once.
            val flags = listOf(value.movieButtonInPanel, value.metallicRim, value.notificationAppIcon,
                value.fullNotificationBody, value.smallLight || value.largeLight,
                value.smallMotion || value.largeMotion, value.countdownEnabled || value.stopwatchEnabled)
            val enabledCount = flags.count { it }
            val fraction = enabledCount.toFloat() / flags.size
            val colors = DynovaTheme.colors
            GlassHeroCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    GlassIconBubble(icon = DynovaIcons.Layers, size = 38.dp, accent = DynovaPreviewAccents.Alert)
                    Column(Modifier.weight(1f)) {
                        DynovaText(if (fa) "بستهٔ سازگاری" else "Compatibility bundle",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        DynovaText(if (fa) "$enabledCount / ${flags.size} فعال" else "$enabledCount / ${flags.size} active",
                            style = DynovaTheme.typography.title, color = colors.textHeadline)
                    }
                    DynovaRadialProgressRing(progress = fraction, color = DynovaPreviewAccents.Alert, size = 52.dp, strokeWidth = 4.dp) {
                        DynovaText("${(fraction * 100).roundToInt()}%", style = DynovaTheme.typography.labelTabular,
                            color = colors.textHeadline, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    flags.forEach { on ->
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape)
                            .background(if (on) DynovaPreviewAccents.Alert else colors.textSecondary.copy(alpha = .15f)))
                    }
                }
                Spacer(Modifier.height(10.dp))
                DynovaText(if (fa) "شمارش بر اساس تنظیمات ذخیره‌شده است؛ نور و حرکت وقتی حداقل یکی از حالت‌ها روشن باشد شمرده می‌شوند."
                    else "Counts saved settings; lighting and motion count when at least one mode is enabled.",
                    style = DynovaTheme.typography.caption, color = colors.textSecondary)
            }
        }
        item(key = "additions") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "گزینه‌های قابل انتخاب" else "OPTIONAL FEATURES")
                GlassCard {
                    if (settings.titanium.enabled) DynovaText(
                        if (fa) "این گزینه‌ها فقط وقتی حالت تیتانیوم خاموش باشد اعمال می‌شوند."
                        else "These options apply only when Titanium is off.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                    @Composable fun toggle(title: String, subtitle: String, checked: Boolean, apply: (LegacyIslandAdditions, Boolean) -> LegacyIslandAdditions) {
                        DynovaSettingRow(icon = DynovaIcons.Layers, title = title, subtitle = subtitle, active = checked,
                            trailing = { DynovaToggle(checked, { v -> change { apply(it, v) } }) })
                    }
                    toggle(if (fa) "پنل موسیقی جمع‌وجور" else "Compact music panel",
                        if (fa) "خاموش: پنل اصلی با همهٔ کنترل‌های قبلی" else "Off: original panel retains its controls", value.compactMusicPanel) { x, v -> x.copy(compactMusicPanel = v) }
                    toggle(if (fa) "دکمهٔ فیلم در پنل" else "Movie button in panel",
                        if (fa) "انتخاب مدت در خود پنل؛ شروع و پایان از خانه هم ممکن است" else "Choose duration in the panel; Home can also start or stop it", value.movieButtonInPanel) { x, v -> x.copy(movieButtonInPanel = v) }
                    toggle(if (fa) "لبهٔ نقره‌ای تیتانیوم" else "Titanium-style silver rim",
                        if (fa) "لبهٔ پیشین با خاموش‌کردن بازمی‌گردد" else "Turn off to restore the original rim", value.metallicRim) { x, v -> x.copy(metallicRim = v) }
                    DynovaSlider(title = if (fa) "شدت لبهٔ نقره‌ای" else "Silver rim intensity", valueText = "${(value.rimIntensity * 100).roundToInt()}%",
                        value = value.rimIntensity, onValueChange = { v -> change { it.copy(rimIntensity = v) } })
                    toggle(if (fa) "آیکون برنامه در اعلان فشرده" else "App icon in compact notifications",
                        if (fa) "به جای تصویر فرستنده، اگر موجود باشد" else "Prefer the app icon to the sender avatar", value.notificationAppIcon) { x, v -> x.copy(notificationAppIcon = v) }
                    toggle(if (fa) "متن بیشتر اعلان در پنل" else "More notification text",
                        if (fa) "برای متن طولانی ممکن است پیمایش لازم شود" else "Long messages may require scrolling", value.fullNotificationBody) { x, v -> x.copy(fullNotificationBody = v) }
                    // Reference parity: one switch per concept. "Activity lighting" and "Per-activity
                    // motion" drive the compact capsule and the open panel together, so the four
                    // size-split switches are kept in step instead of being exposed as four rows.
                    DynovaText(if (fa) "هر فعالیت مستقیم با چیدمان و ابعاد مخصوص خودش باز می‌شود؛ نور و حرکت برای کپسول جمع و پنل باز یکسان است."
                        else "Each activity opens directly in its own bespoke layout and size; light and motion are unified across capsule and panel.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                    toggle(if (fa) "نور فعالیت‌ها" else "Activity lighting",
                        if (fa) "یکسان برای کپسول و پنل" else "Unified across capsule & panel",
                        value.smallLight || value.largeLight) { x, v ->
                        x.copy(smallLight = v, mediumLight = v, largeLight = v)
                    }
                    toggle(if (fa) "حرکت اختصاصی فعالیت‌ها" else "Per-activity motion",
                        if (fa) "مطابق نمایهٔ هر فعالیت" else "Follows each activity profile",
                        value.smallMotion || value.largeMotion) { x, v ->
                        x.copy(smallMotion = v, mediumMotion = v, largeMotion = v)
                    }
                    toggle(if (fa) "نمایش تایمر شمارش معکوس" else "Show countdown timer",
                        if (fa) "کلید اصلی تایمر در صفحهٔ فعالیت‌ها باید روشن باشد" else "The timer master switch in Activities must be on", value.countdownEnabled) { x, v -> x.copy(countdownEnabled = v) }
                    toggle(if (fa) "نمایش کرنومتر" else "Show stopwatch",
                        if (fa) "کنترل مستقل نمایش کرنومتر در جزیره" else "Independent stopwatch visibility", value.stopwatchEnabled) { x, v -> x.copy(stopwatchEnabled = v) }
                    DynovaSettingRow(icon = DynovaIcons.Layers,
                        title = if (fa) "پنهان در حالت افقی" else "Hide in landscape",
                        subtitle = if (fa) "همان تنظیم جهتِ جزیرهٔ قبلی" else "Uses the original island orientation setting",
                        active = !settings.supportLandscape,
                        trailing = { DynovaToggle(!settings.supportLandscape, { hide -> scope.launch { repo.update { it.copy(supportLandscape = !hide) } } }) })
                    Spacer(Modifier.height(8.dp))
                    DynovaText(if (fa) "تم، نور، ژست‌ها و تنظیمات قدیمی در صفحات قبلی باقی‌اند. حالت فیلم برای هر دو جزیره جدا ذخیره می‌شود."
                        else "Original theme, lighting, gestures and settings remain in their existing pages. Movie mode is saved separately for each island.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                }
            }
        }
    }
}
