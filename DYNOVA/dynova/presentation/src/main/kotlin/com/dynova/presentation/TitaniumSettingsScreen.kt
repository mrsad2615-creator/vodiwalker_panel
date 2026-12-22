package com.dynova.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaColorSchemes
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaHeroPanel
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaModalSheet
import com.dynova.designsystem.DynovaPreviewAccents
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaSlider
import com.dynova.designsystem.DynovaTag
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.GlassCard
import com.dynova.designsystem.GlassChip
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.EdgeLightShowMode
import com.dynova.domain.model.GestureAction
import com.dynova.domain.model.MusicVisualizerStyle
import com.dynova.domain.model.NotificationEntryStyle
import com.dynova.domain.model.PrivacyMode
import com.dynova.domain.model.TitaniumIslandSettings
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Opt-in mode settings; the legacy settings object is never overwritten. */
@Composable
internal fun TitaniumSettingsScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val repo = deps.coordinator.settingsRepository
    val settings by repo.settings.collectAsState()
    val t = settings.titanium
    val fa = DynovaTheme.isPersian
    val scope = rememberCoroutineScope()
    // Which gesture's action sheet is open. The preview presents each gesture as one tappable row
    // that opens a chooser; this screen used to inline four segmented rows per gesture, which is
    // 16 controls the preview does not have and is hard to scan on a phone.
    var editingGesture by remember { mutableStateOf<Int?>(null) }
    // Hoisted out of the card so the gesture action sheet, which lives outside it, can list the
    // same options the rows are bound to.
    val gestureActions = remember {
        listOf(
            GestureAction.OPEN_INTERACTIVE, GestureAction.EXPAND_OR_COLLAPSE,
            GestureAction.OPEN_SOURCE_APP, GestureAction.MEDIA_PLAY_PAUSE, GestureAction.MEDIA_NEXT,
            GestureAction.MEDIA_PREVIOUS, GestureAction.SWITCH_ACTIVITY, GestureAction.SHOW_QUICK_ACTIONS,
            GestureAction.EXPAND_NOTIFICATIONS, GestureAction.DISMISS_OR_COLLAPSE,
            GestureAction.HIDE_TEMPORARILY, GestureAction.NONE
        )
    }
    fun change(block: (TitaniumIslandSettings) -> TitaniumIslandSettings) {
        scope.launch { repo.update { current -> current.copy(titanium = block(current.titanium).sanitized()) } }
    }
    DynovaPageColumn(title = if (fa) "جزیرهٔ تیتانیوم" else "Titanium Island",
        subtitle = if (fa) "حالت مستقل، درون DYNOVA" else "A separate mode inside DYNOVA",
        bottomInset = bottomInset, onBack = onBack) {
        item(key = "mode") {
            val colors = DynovaTheme.colors
            val state = if (t.enabled) DynovaPreviewAccents.Privacy else DynovaPreviewAccents.Alert
            DynovaHeroPanel(rim = state) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).background(state, CircleShape))
                            DynovaText(if (t.enabled) { if (fa) "تیتانیوم فعال" else "Titanium on" } else { if (fa) "تیتانیوم خاموش" else "Titanium off" },
                                style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        }
                        DynovaText(if (fa) "فعال‌کردن حالت تیتانیوم" else "Enable Titanium mode",
                            style = DynovaTheme.typography.title, color = colors.textHeadline)
                    }
                    DynovaToggle(t.enabled, { value -> change { it.copy(enabled = value) } })
                }
                Spacer(Modifier.height(14.dp))
                TitaniumCapsuleSample(t)
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("${t.widthDp}dp", "${t.heightDp}dp", "${(t.glassOpacity * 100).roundToInt()}%").forEach {
                        DynovaTag(it, DynovaPreviewAccents.Privacy)
                    }
                }
                Spacer(Modifier.height(11.dp))
                DynovaText(if (fa) "فقط یک جزیره نمایش داده می‌شود. تنظیمات حالت قبلی تغییر نمی‌کنند."
                    else "Only one island is shown at a time. Legacy settings are preserved.",
                    style = DynovaTheme.typography.caption, color = colors.textSecondary)
            }
        }
        item(key = "appearance") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "ظاهر و جایگاه" else "APPEARANCE & POSITION")
                GlassCard {
                    DynovaText(if (fa) "تم تیتانیوم" else "Titanium theme", style = DynovaTheme.typography.body)
                    Spacer(Modifier.height(8.dp))
                    val themes = listOf(DynovaThemeMode.NOIR_GLASS, DynovaThemeMode.OBSIDIAN_CHROME,
                        DynovaThemeMode.CRYSTAL_WHITE, DynovaThemeMode.PRISMATIC_MONO)
                    DynovaSegmentedControl(if (fa) listOf("مشکی", "ابسیدین") else listOf("Noir", "Obsidian"),
                        themes.indexOf(t.themeMode), onSelect = { i -> change { it.copy(themeMode = themes[i]) } })
                    Spacer(Modifier.height(4.dp))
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
                    DynovaSlider(title = if (fa) "جابجایی افقی" else "Horizontal offset", valueText = "${t.offsetXDp} dp",
                        value = t.offsetXDp.toFloat(), valueRange = -140f..140f, onValueChange = { v -> change { it.copy(offsetXDp = v.roundToInt()) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "جابجایی عمودی" else "Vertical offset", valueText = "${t.offsetYDp} dp",
                        value = t.offsetYDp.toFloat(), valueRange = -32f..120f, onValueChange = { v -> change { it.copy(offsetYDp = v.roundToInt()) } })
                    Spacer(Modifier.height(12.dp))
                    DynovaSlider(title = if (fa) "درخشش لبهٔ تیتانیوم" else "Titanium edge", valueText = "${(t.edgeIntensity * 100).roundToInt()}%",
                        value = t.edgeIntensity, onValueChange = { v -> change { it.copy(edgeIntensity = v) } })
                    DynovaText(if (fa) "کپسول به بریدگی نمایشگر تراز می‌شود و هر پنل خودکار به اندازهٔ همان فعالیت باز می‌شود. بدنه برای خوانایی مات است."
                        else "The capsule aligns to the display cutout and each panel auto-sizes to its own activity. The shell stays opaque for readability.",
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
                    DynovaText(if (fa) "کلید نورپردازی و نمایهٔ هر فعالیت هم روی کپسول جمع و هم روی پنل باز همان فعالیت اعمال می‌شود. حرکت کمتر بر همه مقدم است."
                        else "Lighting and each activity profile apply equally to the compact capsule and its open panel. Reduced motion takes precedence.",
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
                        Spacer(Modifier.height(if (row == 0) 8.dp else 4.dp))
                        DynovaSegmentedControl(lightLabels.subList(row * 3, row * 3 + 3), lights.indexOf(t.edgeLightMode) - row * 3,
                            onSelect = { index -> change { it.copy(edgeLightMode = lights[row * 3 + index]) } })
                    }
                    Spacer(Modifier.height(12.dp))
                    DynovaText(if (fa) "نمایشگر موسیقی" else "Music visualizer", style = DynovaTheme.typography.body)
                    DynovaText(if (fa) "حرکت تزئینی است و فرکانس واقعی صدا را تحلیل نمی‌کند." else "Decorative animation; it does not analyze real audio frequencies.", style = DynovaTheme.typography.caption)
                    val visualizers = listOf(MusicVisualizerStyle.HARMONIC_BARS, MusicVisualizerStyle.LIQUID_WAVE,
                        MusicVisualizerStyle.ORBITAL_RING, MusicVisualizerStyle.DOT_MATRIX, MusicVisualizerStyle.VINYL_STUDIO)
                    val visualLabels = if (fa) listOf("میله", "موج", "حلقه", "نقطه", "صفحه") else listOf("Bars", "Wave", "Ring", "Dots", "Vinyl")
                    Spacer(Modifier.height(8.dp))
                    DynovaSegmentedControl(visualLabels.take(3), visualizers.indexOf(t.visualizerStyle),
                        onSelect = { index -> change { it.copy(visualizerStyle = visualizers[index]) } })
                    Spacer(Modifier.height(4.dp))
                    DynovaSegmentedControl(visualLabels.drop(3), visualizers.indexOf(t.visualizerStyle) - 3,
                        onSelect = { index -> change { it.copy(visualizerStyle = visualizers[index + 3]) } })
                    DynovaText(if (fa) "در کپسول جمع، اکولایزر میله‌ای کنار کاور چرخان نمایش داده می‌شود."
                        else "When compact, bars visualizer appears beside the spinning vinyl artwork.", style = DynovaTheme.typography.caption,
                        color = DynovaTheme.colors.textSecondary)
                    Spacer(Modifier.height(12.dp))
                    DynovaText(if (fa) "ورود اعلان" else "Notification entry", style = DynovaTheme.typography.body)
                    Spacer(Modifier.height(8.dp))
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
                    // One row per gesture, exactly as the preview presents it: the row shows the
                    // action currently bound and opens a chooser on tap.
                    @Composable fun gestureRow(title: String, index: Int, bound: GestureAction) {
                        DynovaSettingRow(
                            icon = DynovaIcons.Sliders,
                            title = title,
                            subtitle = titaniumGestureLabel(bound, fa),
                            onClick = { editingGesture = index },
                            trailing = {
                                DynovaIcon(
                                    if (fa) DynovaIcons.ChevronLeft else DynovaIcons.ChevronRight,
                                    contentDescription = null,
                                    size = 14.dp,
                                    tint = DynovaTheme.colors.iconInactive
                                )
                            }
                        )
                    }
                    gestureRow(if (fa) "لمس طولانی" else "Long press", 0, t.longPress)
                    DynovaDivider()
                    gestureRow(if (fa) "کشیدن به چپ" else "Swipe left", 1, t.swipeLeft)
                    DynovaDivider()
                    gestureRow(if (fa) "کشیدن به راست" else "Swipe right", 2, t.swipeRight)
                    DynovaDivider()
                    gestureRow(if (fa) "کشیدن به بالا" else "Swipe up", 3, t.swipeUp)
                    DynovaText(if (fa) "لمس کوتاه همیشه پنل فعالیت را باز یا جمع می‌کند. ژست‌ها به مجوز و قابلیت فعالیت فعلی وابسته‌اند."
                        else "A short tap always opens or closes the activity panel. Gestures depend on permissions and the current activity.",
                        style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
                }
            }
        }
    }

    val editing = editingGesture
    DynovaModalSheet(
        visible = editing != null,
        title = if (fa) "انتخاب عملکرد ژست" else "Assign Gesture Action",
        onDismiss = { editingGesture = null }
    ) {
        if (editing != null) {
            val current = when (editing) {
                0 -> t.longPress
                1 -> t.swipeLeft
                2 -> t.swipeRight
                else -> t.swipeUp
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                gestureActions.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { action ->
                            GlassChip(
                                label = titaniumGestureLabel(action, fa),
                                selected = action == current,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    change { settings ->
                                        when (editing) {
                                            0 -> settings.copy(longPress = action)
                                            1 -> settings.copy(swipeLeft = action)
                                            2 -> settings.copy(swipeRight = action)
                                            else -> settings.copy(swipeUp = action)
                                        }
                                    }
                                    editingGesture = null
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The compact Titanium shell at its saved height, theme and opacity. */
@Composable
private fun TitaniumCapsuleSample(t: TitaniumIslandSettings) {
    val scheme = remember(t.themeMode) { DynovaColorSchemes.forMode(t.themeMode) }
    val accent = DynovaPreviewAccents.Privacy
    val height = t.heightDp.coerceIn(26, 52).dp
    val shape = RoundedCornerShape(50)
    Box(Modifier.fillMaxWidth().height(height + 22.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.width((t.widthDp.coerceIn(120, 280) * 0.72f).dp).height(height).clip(shape)
            .background(Brush.verticalGradient(listOf(scheme.surfaceElevated.copy(alpha = t.glassOpacity), scheme.capsuleBase.copy(alpha = t.glassOpacity))))
            .border(1.dp, scheme.borderStrong.copy(alpha = 0.22f), shape),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp, 4.dp).background(accent.copy(alpha = 0.7f), CircleShape))
            Box(Modifier.size(22.dp, 4.dp).background(scheme.textSecondary.copy(alpha = 0.25f), CircleShape))
            Box(Modifier.size(5.dp).background(accent, CircleShape))
        }
    }
}

/**
 * Titanium's own gesture labels. Kept separate from `gestureActionLabel` because this screen
 * writes to `TitaniumIslandSettings`, whose action set and wording are the preview's titanium
 * variant, not the legacy island's.
 */
private fun titaniumGestureLabel(action: GestureAction, isFa: Boolean): String = when (action) {
    GestureAction.EXPAND_OR_COLLAPSE -> if (isFa) "باز / جمع‌کردن فعالیت" else "Open / Collapse Activity"
    GestureAction.OPEN_INTERACTIVE -> if (isFa) "اقدام هوشمند (پاسخ / صدا)" else "Smart Action (Reply / Volume)"
    GestureAction.OPEN_SOURCE_APP -> if (isFa) "بازکردن برنامه مبدأ" else "Open Source App"
    GestureAction.MEDIA_PLAY_PAUSE -> if (isFa) "پخش / مکث موسیقی" else "Play / Pause"
    GestureAction.MEDIA_NEXT -> if (isFa) "آهنگ بعدی" else "Next Track"
    GestureAction.MEDIA_PREVIOUS -> if (isFa) "آهنگ قبلی" else "Previous Track"
    GestureAction.SWITCH_ACTIVITY -> if (isFa) "تعویض فعالیت" else "Switch Activity"
    GestureAction.SHOW_QUICK_ACTIONS -> if (isFa) "اقدام‌های سریع" else "Quick Actions"
    GestureAction.EXPAND_NOTIFICATIONS -> if (isFa) "بازکردن پنل اعلان سیستم" else "Open Notification Shade"
    GestureAction.DISMISS_OR_COLLAPSE -> if (isFa) "بستن پنل / اعلان" else "Collapse / Dismiss"
    GestureAction.HIDE_TEMPORARILY -> if (isFa) "مخفی‌سازی موقت" else "Hide Temporarily"
    GestureAction.NONE -> if (isFa) "غیرفعال" else "None"
}
