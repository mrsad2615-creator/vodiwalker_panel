package com.dynova.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaSlider
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.GlassCard
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.EdgeLightShowMode
import com.dynova.domain.model.MusicVisualizerStyle
import com.dynova.domain.model.NotificationEntryStyle
import com.dynova.domain.model.GestureAction
import com.dynova.domain.model.PrivacyMode
import com.dynova.domain.model.TitaniumIslandSettings
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Opt-in mode settings; the legacy settings object is never overwritten. */
@Composable
internal fun TitaniumSettingsScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val repo = deps.coordinator.settingsRepository
    val settings by repo.settings.collectAsState()
    val t = settings.titanium
    val fa = DynovaTheme.isPersian
    val scope = rememberCoroutineScope()
    fun change(block: (TitaniumIslandSettings) -> TitaniumIslandSettings) {
        scope.launch { repo.update { current -> current.copy(titanium = block(current.titanium).sanitized()) } }
    }
    DynovaPageColumn(title = if (fa) "جزیرهٔ تیتانیوم" else "Titanium Island",
        subtitle = if (fa) "حالت مستقل، درون DYNOVA" else "A separate mode inside DYNOVA",
        bottomInset = bottomInset, onBack = onBack) {
        item(key = "mode") {
            GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Island,
                    title = if (fa) "فعال‌کردن حالت تیتانیوم" else "Enable Titanium mode",
                    subtitle = if (fa) "خاموش: بازگشت به جزیرهٔ فعلی؛ کلید اصلی خانه همچنان بر نمایش کنترل دارد."
                        else "Off returns to the original island. The Home master switch still controls display.",
                    active = t.enabled, trailing = { DynovaToggle(t.enabled, { value -> change { it.copy(enabled = value) } }) })
                DynovaText(if (fa) "فقط یک جزیره نمایش داده می‌شود. تنظیمات حالت قبلی تغییر نمی‌کنند."
                    else "Only one island is shown at a time. Legacy settings are preserved.",
                    style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
            }
        }
        item(key = "appearance") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "ظاهر و جایگاه" else "APPEARANCE & POSITION")
                GlassCard {
                    DynovaText(if (fa) "تم تیتانیوم" else "Titanium theme", style = DynovaTheme.typography.body)
                    val themes = listOf(DynovaThemeMode.NOIR_GLASS, DynovaThemeMode.OBSIDIAN_CHROME,
                        DynovaThemeMode.CRYSTAL_WHITE, DynovaThemeMode.PRISMATIC_MONO)
                    DynovaSegmentedControl(if (fa) listOf("مشکی", "ابسیدین") else listOf("Noir", "Obsidian"),
                        themes.indexOf(t.themeMode), onSelect = { i -> change { it.copy(themeMode = themes[i]) } })
                    DynovaSegmentedControl(if (fa) listOf("سفید", "منشوری") else listOf("White", "Prismatic"),
                        themes.indexOf(t.themeMode) - 2, onSelect = { i -> change { it.copy(themeMode = themes[i + 2]) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "تیرگی شیشه" else "Glass opacity", valueText = "${(t.glassOpacity * 100).roundToInt()}%",
                        value = t.glassOpacity, valueRange = 0.85f..0.99f, onValueChange = { v -> change { it.copy(glassOpacity = v) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "عرض کپسول" else "Capsule width", valueText = "${t.widthDp} dp",
                        value = t.widthDp.toFloat(), valueRange = 132f..300f, onValueChange = { v -> change { it.copy(widthDp = v.roundToInt()) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "ارتفاع کپسول" else "Capsule height", valueText = "${t.heightDp} dp",
                        value = t.heightDp.toFloat(), valueRange = 28f..56f, onValueChange = { v -> change { it.copy(heightDp = v.roundToInt()) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "عرض پنل باز" else "Expanded panel width", valueText = "${(t.panelWidthFraction * 100).roundToInt()}%",
                        value = t.panelWidthFraction, valueRange = 0.80f..0.98f, onValueChange = { v -> change { it.copy(panelWidthFraction = v) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "جابجایی افقی" else "Horizontal offset", valueText = "${t.offsetXDp} dp",
                        value = t.offsetXDp.toFloat(), valueRange = -140f..140f, onValueChange = { v -> change { it.copy(offsetXDp = v.roundToInt()) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "جابجایی عمودی" else "Vertical offset", valueText = "${t.offsetYDp} dp",
                        value = t.offsetYDp.toFloat(), valueRange = -32f..120f, onValueChange = { v -> change { it.copy(offsetYDp = v.roundToInt()) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "درخشش لبهٔ تیتانیوم" else "Titanium edge", valueText = "${(t.edgeIntensity * 100).roundToInt()}%",
                        value = t.edgeIntensity, onValueChange = { v -> change { it.copy(edgeIntensity = v) } })
                    DynovaText(if (fa) "ابعاد و جایگاه به بریدگی نمایشگر و محدودهٔ امن دستگاه وابسته‌اند. بدنه عمداً مات است."
                        else "Dimensions and positioning are constrained by the display cutout and safe area. The shell is intentionally opaque.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                }
            }
        }
        item(key = "unified_sizes") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "نور، حرکت و جهت نمایش" else "LIGHT, MOTION & ORIENTATION")
                GlassCard {
                    @Composable fun sizeToggle(title: String, checked: Boolean, update: (TitaniumIslandSettings, Boolean) -> TitaniumIslandSettings) {
                        DynovaSettingRow(icon = DynovaIcons.Layers, title = title, active = checked,
                            trailing = { DynovaToggle(checked, { value -> change { update(it, value) } }) })
                    }
                    sizeToggle(if (fa) "پنهان در حالت افقی" else "Hide in landscape", t.hideInLandscape) { x, v -> x.copy(hideInLandscape = v) }
                    DynovaText(if (fa) "لمس، پنل اختصاصی همان فعالیت را باز می‌کند. تماس ورودی ممکن است خودکار باز شود."
                        else "Tap opens the panel for the current activity. Incoming calls may open automatically.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                    sizeToggle(if (fa) "نورپردازی فعالیت‌ها" else "Activity lighting", t.lightingEnabled) { x, v -> x.copy(lightingEnabled = v) }
                    sizeToggle(if (fa) "نور نمای خلاصه" else "Summary lighting", t.smallLight) { x, v -> x.copy(smallLight = v) }
                    sizeToggle(if (fa) "نور پنل فعالیت" else "Activity panel lighting", t.largeLight) { x, v -> x.copy(largeLight = v) }
                    sizeToggle(if (fa) "حرکت نمای خلاصه" else "Summary motion", t.smallMotion) { x, v -> x.copy(smallMotion = v) }
                    sizeToggle(if (fa) "حرکت پنل فعالیت" else "Activity panel motion", t.largeMotion) { x, v -> x.copy(largeMotion = v) }
                    DynovaText(if (fa) "این کلیدهای مشترک، تنظیمات نور و حرکت هر فعالیت را محدود می‌کنند و آنها را بازنویسی نمی‌کنند. حرکت کمتر بر همه مقدم است."
                        else "These shared switches limit, but do not overwrite, each activity’s light and motion profile. Reduced motion takes precedence.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                }
            }
        }
        item(key = "titanium_effects") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "جلوه‌های تیتانیوم" else "TITANIUM EFFECTS")
                GlassCard {
                    DynovaText(if (fa) "این تنظیم‌ها مستقل از حالت قبلی ذخیره می‌شوند. برای دیدن نور، کلید نورپردازی فعالیت‌ها باید روشن باشد."
                        else "These settings are saved separately. Activity lighting must be on to see light effects.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                    @Composable fun effectToggle(label: String, checked: Boolean, update: (TitaniumIslandSettings, Boolean) -> TitaniumIslandSettings) {
                        DynovaSettingRow(icon = DynovaIcons.Appearance, title = label, active = checked,
                            trailing = { DynovaToggle(checked, { v -> change { update(it, v) } }) })
                    }
                    effectToggle(if (fa) "رنگ نور و کنترل‌های تیتانیوم" else "Titanium light and control colors", t.colorfulEffects) { x, v -> x.copy(colorfulEffects = v) }
                    effectToggle(if (fa) "نور زمینهٔ موسیقی" else "Music ambient light", t.musicAuroraBackdrop) { x, v -> x.copy(musicAuroraBackdrop = v) }
                    effectToggle(if (fa) "حرکت مطابق نمایهٔ فعالیت" else "Use activity motion profile", t.useActivityMotion) { x, v -> x.copy(useActivityMotion = v) }
                    DynovaText(if (fa) "نمایهٔ حرکت هر فعالیت با حالت قبلی مشترک است؛ کلیدهای حرکت و کاهش حرکت تیتانیوم همچنان مقدم‌اند."
                        else "Activity motion profiles are shared with the legacy island; Titanium motion and reduced-motion switches still apply.",
                        style = DynovaTheme.typography.caption, color = DynovaTheme.colors.textSecondary)
                    Spacer(Modifier.height(12.dp))
                    DynovaText(if (fa) "سبک نور لبه" else "Edge lighting style", style = DynovaTheme.typography.body)
                    val lights = listOf(EdgeLightShowMode.AURORA_FLOW, EdgeLightShowMode.BEAT_PULSE, EdgeLightShowMode.PRISM_SWEEP,
                        EdgeLightShowMode.VELVET_GLOW, EdgeLightShowMode.TWIN_COMETS, EdgeLightShowMode.OFF)
                    val lightLabels = if (fa) listOf("شفق", "تپش", "منشور", "مخمل", "دنباله", "خاموش")
                        else listOf("Aurora", "Pulse", "Prism", "Velvet", "Comets", "Off")
                    (0..1).forEach { row ->
                        DynovaSegmentedControl(lightLabels.subList(row * 3, row * 3 + 3), lights.indexOf(t.edgeLightMode) - row * 3,
                            onSelect = { index -> change { it.copy(edgeLightMode = lights[row * 3 + index]) } })
                    }
                    Spacer(Modifier.height(12.dp))
                    DynovaText(if (fa) "نمایشگر موسیقی" else "Music visualizer", style = DynovaTheme.typography.body)
                    DynovaText(if (fa) "حرکت تزئینی است و فرکانس واقعی صدا را تحلیل نمی‌کند." else "Decorative animation; it does not analyze real audio frequencies.", style = DynovaTheme.typography.caption)
                    val visualizers = listOf(MusicVisualizerStyle.HARMONIC_BARS, MusicVisualizerStyle.LIQUID_WAVE,
                        MusicVisualizerStyle.ORBITAL_RING, MusicVisualizerStyle.DOT_MATRIX, MusicVisualizerStyle.VINYL_STUDIO)
                    val visualLabels = if (fa) listOf("میله", "موج", "حلقه", "نقطه", "صفحه") else listOf("Bars", "Wave", "Ring", "Dots", "Vinyl")
                    DynovaSegmentedControl(visualLabels.take(3), visualizers.indexOf(t.visualizerStyle),
                        onSelect = { index -> change { it.copy(visualizerStyle = visualizers[index]) } })
                    DynovaSegmentedControl(visualLabels.drop(3), visualizers.indexOf(t.visualizerStyle) - 3,
                        onSelect = { index -> change { it.copy(visualizerStyle = visualizers[index + 3]) } })
                    DynovaText(if (fa) "در پنل جمع‌وجور، حالت صفحه با نمایشگر میله‌ای جایگزین می‌شود."
                        else "In the compact panel, Vinyl uses the bars visualizer.", style = DynovaTheme.typography.caption,
                        color = DynovaTheme.colors.textSecondary)
                    Spacer(Modifier.height(12.dp))
                    DynovaText(if (fa) "ورود اعلان" else "Notification entry", style = DynovaTheme.typography.body)
                    val entries = listOf(NotificationEntryStyle.SILK_GLIDE, NotificationEntryStyle.LIQUID_BLOOM, NotificationEntryStyle.ELASTIC_POP)
                    DynovaSegmentedControl(if (fa) listOf("آرام", "مایع", "جهشی") else listOf("Silk", "Liquid", "Elastic"),
                        entries.indexOf(t.notificationMotion), onSelect = { index -> change { it.copy(notificationMotion = entries[index]) } })
                }
            }
        }
        item(key = "activities") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "فعالیت‌های حالت تیتانیوم" else "TITANIUM ACTIVITIES")
                GlassCard {
                    @Composable fun toggle(title: String, checked: Boolean, update: (TitaniumIslandSettings, Boolean) -> TitaniumIslandSettings) {
                        DynovaSettingRow(icon = DynovaIcons.Layers, title = title, active = checked,
                            trailing = { DynovaToggle(checked, { value -> change { update(it, value) } }) })
                    }
                    toggle(if (fa) "موسیقی" else "Music", t.music) { x, v -> x.copy(music = v) }
                    toggle(if (fa) "تماس" else "Calls", t.calls) { x, v -> x.copy(calls = v) }
                    toggle(if (fa) "اعلان‌ها" else "Notifications", t.notifications) { x, v -> x.copy(notifications = v) }
                    toggle(if (fa) "تایمر" else "Timer", t.timer) { x, v -> x.copy(timer = v) }
                    toggle(if (fa) "کرنومتر" else "Stopwatch", t.stopwatch) { x, v -> x.copy(stopwatch = v) }
                    toggle(if (fa) "باتری و شارژ" else "Battery & charging", t.battery) { x, v -> x.copy(battery = v) }
                    toggle(if (fa) "اتصال و حالت دستگاه" else "Connectivity & device modes", t.connectivity) { x, v -> x.copy(connectivity = v) }
                    toggle(if (fa) "نمایشگر متحرک موسیقی" else "Music visualizer", t.visualizerEnabled) { x, v -> x.copy(visualizerEnabled = v) }
                    toggle(if (fa) "حرکت کمتر" else "Reduced motion", t.reducedMotion) { x, v -> x.copy(reducedMotion = v) }
                }
            }
        }
        item(key = "privacy") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "حریم خصوصی و تعامل" else "PRIVACY & INTERACTION")
                GlassCard {
                    DynovaText(if (fa) "نمایش محتوای حساس" else "Sensitive content", style = DynovaTheme.typography.body)
                    Spacer(Modifier.height(8.dp))
                    val modes = listOf(PrivacyMode.OFF, PrivacyMode.LOCKSCREEN_ONLY, PrivacyMode.ALWAYS_HIDE_CONTENT)
                    DynovaSegmentedControl(options = if (fa) listOf("نمایش", "پنهان روی قفل", "همیشه پنهان") else listOf("Show", "Hide on lock", "Always hide"),
                        selectedIndex = modes.indexOf(t.privacy).coerceAtLeast(0), onSelect = { i -> change { it.copy(privacy = modes[i]) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "جمع‌شدن خودکار پنل" else "Auto-collapse panel",
                        valueText = if (t.autoCollapseSeconds == 0) (if (fa) "خاموش" else "Off") else "${t.autoCollapseSeconds} s",
                        value = t.autoCollapseSeconds.toFloat(), valueRange = 0f..20f,
                        onValueChange = { v -> change { it.copy(autoCollapseSeconds = if (v < 4f) 0 else v.roundToInt()) } })
                    Spacer(Modifier.height(12.dp))
                    @Composable fun gestureChoices(title: String, selected: GestureAction,
                        update: (TitaniumIslandSettings, GestureAction) -> TitaniumIslandSettings) {
                        DynovaText(title, style = DynovaTheme.typography.body)
                        val actions = listOf(GestureAction.OPEN_INTERACTIVE, GestureAction.EXPAND_OR_COLLAPSE,
                            GestureAction.OPEN_SOURCE_APP, GestureAction.MEDIA_PLAY_PAUSE, GestureAction.MEDIA_NEXT,
                            GestureAction.MEDIA_PREVIOUS, GestureAction.SWITCH_ACTIVITY, GestureAction.SHOW_QUICK_ACTIONS,
                            GestureAction.EXPAND_NOTIFICATIONS, GestureAction.DISMISS_OR_COLLAPSE,
                            GestureAction.HIDE_TEMPORARILY, GestureAction.NONE)
                        val labels = if (fa) listOf("کنترل‌ها", "باز/بسته", "برنامه", "پخش/مکث", "بعدی", "قبلی", "فعالیت", "اقدام‌ها", "اعلان‌ها", "بستن", "پنهان", "هیچ")
                            else listOf("Controls", "Expand", "Source", "Play", "Next", "Previous", "Activity", "Actions", "Notices", "Close", "Hide", "None")
                        for (row in 0..3) {
                            DynovaSegmentedControl(labels.subList(row * 3, row * 3 + 3), actions.indexOf(selected) - row * 3,
                                onSelect = { index -> change { update(it, actions[row * 3 + index]) } })
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    gestureChoices(if (fa) "لمس طولانی" else "Long press", t.longPress) { x, a -> x.copy(longPress = a) }
                    gestureChoices(if (fa) "کشیدن به چپ" else "Swipe left", t.swipeLeft) { x, a -> x.copy(swipeLeft = a) }
                    gestureChoices(if (fa) "کشیدن به راست" else "Swipe right", t.swipeRight) { x, a -> x.copy(swipeRight = a) }
                    gestureChoices(if (fa) "کشیدن به بالا" else "Swipe up", t.swipeUp) { x, a -> x.copy(swipeUp = a) }
                    DynovaText(if (fa) "لمس کوتاه همیشه پنل فعالیت را باز یا جمع می‌کند. ژست‌ها به مجوز و قابلیت فعالیت فعلی وابسته‌اند."
                        else "A short tap always opens or closes the activity panel. Gestures depend on permissions and the current activity.",
                        style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
                }
            }
        }
    }
}
