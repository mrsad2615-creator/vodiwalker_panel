package com.dynova.presentation

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.core.TimeFormatter
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.ActivityVisualProfile
import com.dynova.domain.model.baseActivityProfileFor
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.EdgeLightShowMode
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.IslandMotionStyle
import com.dynova.domain.model.profileFor
import com.dynova.overlay.TestScenario
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.DynovaPreviewAccents
import com.dynova.designsystem.DynovaRadialProgressRing
import com.dynova.designsystem.DynovaEmptyState
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaModalSheet
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaSlider
import com.dynova.designsystem.DynovaSpacing
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassCard
import com.dynova.designsystem.GlassChip
import com.dynova.designsystem.GlassHeroCard
import com.dynova.designsystem.GlassIconBubble
import com.dynova.designsystem.dynovaBackdropBlur
import com.dynova.designsystem.dynovaPressable
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.GestureAction
import com.dynova.domain.model.GestureSensitivity
import androidx.activity.compose.BackHandler
import com.dynova.domain.model.MultiIslandStyle
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.domain.model.StatusBarPlacement
import com.dynova.domain.model.PriorityCategory
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.engine.TimerPresets
import com.dynova.domain.engine.TimerRepeat
import com.dynova.domain.engine.TimerRepeatPolicy
import com.dynova.domain.model.TimerMode
import com.dynova.overlay.OverlayGeometryEngine
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.StatusBarIntegration
import com.dynova.overlay.statusBarIntegration
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

// ============================================================================
// 5. ACTIVITIES SCREEN (Real Timer/Stopwatch + Multi-Island + Smart Priority + Quick Actions)
// ============================================================================

@Composable
internal fun ActivitiesScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp
) {
    val coord = deps.coordinator
    val repo = coord.settingsRepository
    val settings by repo.settings.collectAsState()
    val timer by coord.timerEngine.activeTimer.collectAsState()
    val qaState by coord.quickActionState.collectAsState()
    val activeTest by coord.activeTestScenario.collectAsState()
    val screenOn by coord.batteryMonitor.isScreenInteractive.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian

    var timerTab by remember { mutableIntStateOf(0) } // 0 = Countdown, 1 = Stopwatch
    var customMinutes by remember { mutableIntStateOf(5) }
    var customSeconds by remember { mutableIntStateOf(0) }
    val customDurationMs = customMinutes * 60_000L + customSeconds * 1_000L
    // Presets start at the built-in four and converge on this person's timers as they use
    // them. Kept in the screen rather than the settings store until the store has a list
    // colour that survives the DataStore round trip.
    var timerPresets by remember { mutableStateOf(TimerPresets.defaults()) }
    var repeatMode by remember { mutableStateOf(TimerRepeat.NONE) }
    var selectedVisual by remember { mutableStateOf(ActivityVisualCategory.MUSIC) }
    var showActivityTools by remember { mutableStateOf(false) }

    DynovaPageColumn(
        title = if (isFa) "فعالیت‌های زنده و اولویت" else "Live Activities & Priority",
        subtitle = if (isFa) "تایمر و کرنومتر واقعی، چند کپسولی و اقدام‌های سریع" else "Precision timer, Multi-Island, Smart Priority & Quick Actions",
        bottomInset = bottomInset
    ) {
        item(key = "activity_visual_studio") {
            val profile = settings.baseActivityProfileFor(selectedVisual, IslandVisualSize.LARGE)
            fun saveProfile(transform: (ActivityVisualProfile) -> ActivityVisualProfile) {
                val category = selectedVisual
                scope.launch { repo.update { current ->
                    val previous = current.baseActivityProfileFor(category, IslandVisualSize.LARGE)
                    current.copy(unifiedActivityVisualProfiles = current.unifiedActivityVisualProfiles + (category to transform(previous)))
                } }
            }
            val categories = ActivityVisualCategory.values().toList()
            fun label(category: ActivityVisualCategory): String = when(category) {
                ActivityVisualCategory.MUSIC -> if (isFa) "موسیقی" else "Music"
                ActivityVisualCategory.CALL -> if (isFa) "تماس" else "Call"
                ActivityVisualCategory.NOTIFICATION -> if (isFa) "اعلان" else "Notification"
                ActivityVisualCategory.BATTERY -> if (isFa) "باتری و شارژ" else "Battery"
                ActivityVisualCategory.TIMER -> if (isFa) "تایمر" else "Timer"
                ActivityVisualCategory.CONNECTIVITY -> if (isFa) "هدفون" else "Headphones"
                ActivityVisualCategory.VOLUME -> if (isFa) "صدا" else "Volume"
                ActivityVisualCategory.DND -> if (isFa) "مزاحم نشوید" else "Focus"
                ActivityVisualCategory.RINGER -> if (isFa) "زنگ" else "Ringer"
                ActivityVisualCategory.FLASHLIGHT -> if (isFa) "چراغ‌قوه" else "Flashlight"
            }
            fun accent(category: ActivityVisualCategory) = when (category) {
                ActivityVisualCategory.MUSIC, ActivityVisualCategory.DND -> DynovaPreviewAccents.Music
                ActivityVisualCategory.CALL, ActivityVisualCategory.BATTERY -> DynovaPreviewAccents.Call
                ActivityVisualCategory.NOTIFICATION, ActivityVisualCategory.TIMER, ActivityVisualCategory.FLASHLIGHT -> DynovaPreviewAccents.Alert
                ActivityVisualCategory.CONNECTIVITY, ActivityVisualCategory.VOLUME -> DynovaPreviewAccents.Privacy
                ActivityVisualCategory.RINGER -> DynovaPreviewAccents.Rose
            }
            val preview = when(selectedVisual) {
                ActivityVisualCategory.MUSIC -> TestScenario.MUSIC
                ActivityVisualCategory.CALL -> TestScenario.INCOMING_CALL
                ActivityVisualCategory.NOTIFICATION -> TestScenario.NOTIFICATION
                ActivityVisualCategory.BATTERY -> TestScenario.CHARGING
                ActivityVisualCategory.TIMER -> TestScenario.TIMER
                ActivityVisualCategory.CONNECTIVITY -> TestScenario.HEADPHONES
                ActivityVisualCategory.VOLUME -> TestScenario.VOLUME_HUD
                ActivityVisualCategory.DND -> TestScenario.FOCUS_DND
                ActivityVisualCategory.RINGER -> TestScenario.RINGER_SILENT
                ActivityVisualCategory.FLASHLIGHT -> TestScenario.FLASHLIGHT
            }
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "شخصی‌سازی مستقل فعالیت‌ها" else "INDIVIDUAL ACTIVITY STYLES")
                GlassCard {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                        categories.forEach { cat -> GlassChip(label = label(cat), selected = selectedVisual == cat,
                            accent = accent(cat), onClick = { selectedVisual = cat }) }
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    DynovaText(if (isFa) "ظاهر و حرکت ${label(selectedVisual)} برای خود فعالیت ذخیره می‌شود؛ پنل هر فعالیت محتوای مخصوص خود را دارد. برای نور، کلید اصلی نور را روشن کنید."
                        else "Appearance and motion are saved for ${label(selectedVisual)}. Each activity has its own panel. Enable master lighting to see light effects.",
                        style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    if (settings.titanium.enabled && !settings.titanium.useActivityMotion) {
                        DynovaText(if (isFa) "حرکت اختصاصی در تنظیمات تیتانیوم خاموش است؛ برای دیدن تفاوت هر فعالیت آن را روشن کنید."
                            else "Activity motion is off in Titanium settings; enable it to see each activity's motion.",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    GlassCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            val activityIcon = when (selectedVisual) {
                                ActivityVisualCategory.MUSIC -> DynovaIcons.MusicNote
                                ActivityVisualCategory.CALL -> DynovaIcons.Phone
                                ActivityVisualCategory.NOTIFICATION -> DynovaIcons.Bell
                                ActivityVisualCategory.BATTERY -> DynovaIcons.Battery
                                ActivityVisualCategory.TIMER -> DynovaIcons.Timer
                                ActivityVisualCategory.CONNECTIVITY -> DynovaIcons.Headphones
                                ActivityVisualCategory.VOLUME -> DynovaIcons.Volume
                                ActivityVisualCategory.DND -> DynovaIcons.FocusMoon
                                ActivityVisualCategory.RINGER -> DynovaIcons.Silent
                                ActivityVisualCategory.FLASHLIGHT -> DynovaIcons.Flashlight
                            }
                            GlassIconBubble(icon = activityIcon, active = profile.lightEnabled, size = 38.dp, accent = accent(selectedVisual))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                DynovaText(label(selectedVisual), style = DynovaTheme.typography.title,
                                    color = colors.textHeadline, maxLines = 1)
                                DynovaText(
                                    (if (profile.lightEnabled) { if (isFa) "نور روشن" else "Light on" }
                                        else { if (isFa) "نور خاموش" else "Light off" }) + " · " +
                                        (if (profile.motionEnabled) { if (isFa) "حرکت" else "Motion" }
                                        else { if (isFa) "ساکن" else "Still" }),
                                    style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                            }
                            DynovaRadialProgressRing(progress = profile.intensity, color = if (colors.isLight) colors.iconActive else accent(selectedVisual),
                                size = 48.dp, strokeWidth = 4.dp) {
                                DynovaText("${(profile.intensity * 100).roundToInt()}%",
                                    style = DynovaTheme.typography.labelTabular, color = colors.textHeadline, maxLines = 1)
                            }
                        }
                    }
                    if (preview != null) {
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        GlassButton(text = if (isFa) "پیش‌نمایش ${label(selectedVisual)}" else "Preview ${label(selectedVisual)}", icon = DynovaIcons.Play,
                            onClick = { coord.previewTestScenario(preview, IslandVisualSize.LARGE) }, modifier = Modifier.fillMaxWidth(), primary = true)
                        if (activeTest != null) GlassButton(text = if (isFa) "پایان پیش‌نمایش" else "Stop preview", icon = DynovaIcons.Close,
                            onClick = coord::stopTestMode, modifier = Modifier.fillMaxWidth())
                    }
                    DynovaDivider()
                    DynovaSettingRow(icon = DynovaIcons.Appearance, title = if (isFa) "رنگ پوستهٔ فعالیت" else "Activity surface colour",
                        subtitle = if (isFa) "برای همهٔ فعالیت‌ها؛ مستقل از نور متحرک. برای ظاهر قبلی خاموش کنید." else "For all activities, independent of animated lights. Turn off for the previous neutral surface.",
                        active = settings.activityColorsEnabled, trailing = { DynovaToggle(settings.activityColorsEnabled, { v ->
                            scope.launch { repo.update { it.copy(activityColorsEnabled = v) } }
                        }) })
                    DynovaSettingRow(icon = DynovaIcons.Sparkle, title = if (isFa) "جلوهٔ نور" else "Light effects",
                        active = profile.lightEnabled, trailing = { DynovaToggle(profile.lightEnabled, { v -> saveProfile { it.copy(lightEnabled = v) } }) })
                    DynovaSettingRow(icon = DynovaIcons.Aurora, title = if (isFa) "حرکت تزئینی" else "Decorative motion",
                        subtitle = if (isFa) "تایمر زنده همیشه به‌روز می‌ماند" else "Live timers keep updating",
                        active = profile.motionEnabled, trailing = { DynovaToggle(profile.motionEnabled, { v -> saveProfile { it.copy(motionEnabled = v) } }) })
                    DynovaDivider()
                    DynovaText(if (isFa) "رنگ پوسته و نور این فعالیت" else "Activity surface and light colour", style = DynovaTheme.typography.label, color = colors.textSecondary)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                        ActivityAccent.values().forEach { choice ->
                            val label = when (choice) {
                                ActivityAccent.AUTO -> if (isFa) "هوشمند" else "Auto"
                                ActivityAccent.OCEAN -> if (isFa) "آبی" else "Ocean"
                                ActivityAccent.VIOLET -> if (isFa) "بنفش" else "Violet"
                                ActivityAccent.SUNSET -> if (isFa) "غروب" else "Sunset"
                                ActivityAccent.EMERALD -> if (isFa) "سبز" else "Emerald"
                            }
                            GlassChip(label = label, selected = profile.accent == choice, onClick = { saveProfile { it.copy(accent = choice) } })
                        }
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    DynovaText(if (isFa) "سبک نور این فعالیت" else "Light style for this activity", style = DynovaTheme.typography.label, color = colors.textSecondary)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                        EdgeLightShowMode.values().forEach { mode ->
                            val label = when (mode) {
                                EdgeLightShowMode.AURORA_FLOW -> if (isFa) "شفق" else "Aurora"
                                EdgeLightShowMode.BEAT_PULSE -> if (isFa) "نبض" else "Pulse"
                                EdgeLightShowMode.PRISM_SWEEP -> if (isFa) "منشور" else "Prism"
                                EdgeLightShowMode.VELVET_GLOW -> if (isFa) "مخمل" else "Velvet"
                                EdgeLightShowMode.TWIN_COMETS -> if (isFa) "دنباله‌دار" else "Comets"
                                EdgeLightShowMode.OFF -> if (isFa) "خاموش" else "Off"
                            }
                            GlassChip(label = label, selected = profile.lightMode == mode, onClick = { saveProfile { it.copy(lightMode = mode) } })
                        }
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    DynovaText(if (isFa) "حرکت باز شدن" else "Opening motion", style = DynovaTheme.typography.label, color = colors.textSecondary)
                    DynovaSegmentedControl(options = if (isFa) listOf("آرام", "روان", "شاد") else listOf("Soft", "Fluid", "Expressive"),
                        selectedIndex = IslandMotionStyle.values().indexOf(profile.openMotion),
                        onSelect = { i -> saveProfile { it.copy(openMotion = IslandMotionStyle.values()[i]) } })
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    DynovaText(if (isFa) "حرکت بسته شدن" else "Closing motion", style = DynovaTheme.typography.label, color = colors.textSecondary)
                    DynovaSegmentedControl(options = if (isFa) listOf("آرام", "روان", "شاد") else listOf("Soft", "Fluid", "Expressive"),
                        selectedIndex = IslandMotionStyle.values().indexOf(profile.closeMotion),
                        onSelect = { i -> saveProfile { it.copy(closeMotion = IslandMotionStyle.values()[i]) } })
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    DynovaSlider(title = if (isFa) "شدت نور" else "Light intensity", valueText = "${(profile.intensity * 100).roundToInt()}%",
                        value = profile.intensity, valueRange = 0.2f..1f, onValueChange = { v -> saveProfile { it.copy(intensity = v) } })
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    GlassButton(text = if (isFa) "بازگشت به ظاهر قبلی این فعالیت" else "Restore previous activity style", icon = DynovaIcons.Refresh,
                        modifier = Modifier.fillMaxWidth(), onClick = {
                            val cat = selectedVisual
                            scope.launch { repo.update { current ->
                                current.copy(unifiedActivityVisualProfiles = current.unifiedActivityVisualProfiles - cat)
                            } }
                        })
                }
            }
        }

        item(key = "activity_tools_toggle") {
            GlassButton(text = if (showActivityTools) { if (isFa) "بستن ابزارهای پیشرفته" else "Hide advanced tools" }
                else { if (isFa) "تایمر، اولویت‌ها و ابزارهای بیشتر" else "Timer, priority & more" },
                icon = DynovaIcons.Layers, onClick = { showActivityTools = !showActivityTools }, modifier = Modifier.fillMaxWidth())
        }
        if (showActivityTools) {
        // Real Timer & Stopwatch Studio
        item(key = "timer_studio") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "تایمر و کرنومتر زنده" else "TIMER & STOPWATCH ENGINE")
                GlassHeroCard {
                    DynovaSegmentedControl(
                        options = if (isFa) listOf("شمارش معکوس", "کرنومتر") else listOf("Countdown", "Stopwatch"),
                        selectedIndex = timerTab,
                        onSelect = { timerTab = it }
                    )
                    Spacer(Modifier.height(DynovaSpacing.Space20))

                    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
                    val canTick = screenOn && lifecycle.isAtLeast(Lifecycle.State.STARTED)
                    var nowElapsed by remember { mutableLongStateOf(coord.clock.elapsedRealtime()) }
                    LaunchedEffect(timer?.isRunning, timer?.timerId, canTick) {
                        nowElapsed = coord.clock.elapsedRealtime()
                        if (timer?.isRunning == true && canTick) {
                            while (isActive) {
                                delay(100L)
                                nowElapsed = coord.clock.elapsedRealtime()
                            }
                        }
                    }
                    val currentTimer = timer
                    val displayText = if (currentTimer != null) {
                        when (currentTimer.mode) {
                            TimerMode.COUNTDOWN -> {
                                val rem = when {
                                    currentTimer.isFinished -> 0L
                                    currentTimer.isRunning ->
                                        (currentTimer.targetElapsedMs - nowElapsed).coerceIn(0L, currentTimer.totalDurationMs)
                                    else -> currentTimer.accumulatedMs.coerceIn(0L, currentTimer.totalDurationMs)
                                }
                                TimeFormatter.formatDuration(rem)
                            }
                            TimerMode.STOPWATCH -> {
                                val el = if (currentTimer.isRunning) {
                                    currentTimer.accumulatedMs + (nowElapsed - currentTimer.startElapsedMs).coerceAtLeast(0L)
                                } else currentTimer.accumulatedMs
                                TimeFormatter.formatStopwatch(el, includeTenths = true)
                            }
                        }
                    } else if (timerTab == 0) {
                        TimeFormatter.formatDuration(customDurationMs)
                    } else {
                        "00:00.0"
                    }

                    // Tabular Display digits — zero horizontal jitter on change (Section 2.6 & 6)
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        DynovaText(
                            text = displayText,
                            style = DynovaTheme.typography.display,
                            color = colors.textHighlight,
                            maxLines = 1
                        )
                    }

                    Spacer(Modifier.height(DynovaSpacing.Space16))

                    if (currentTimer == null) {
                        if (timerTab == 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                            ) {
                                listOf(1, 5, 25, 50).forEach { mins ->
                                    GlassChip(
                                        label = if (mins == 25) (if (isFa) "۲۵د تمرکز" else "25m Focus") else "${mins}m",
                                        selected = customMinutes == mins && customSeconds == 0,
                                        onClick = { customMinutes = mins; customSeconds = 0 },
                                        modifier = Modifier.weight(if (mins == 25) 1.3f else 1f)
                                    )
                                }
                            }
                            Spacer(Modifier.height(DynovaSpacing.Space12))
                            DynovaSectionHeader(
                                title = if (isFa) "تایمرهای همیشگی" else "YOUR TIMERS"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                            ) {
                                TimerPresets.forDisplay(timerPresets).forEach { preset ->
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        GlassChip(
                                            label = preset.label,
                                            selected = false,
                                            onClick = {
                                                timerPresets = TimerPresets.promote(timerPresets, preset.id)
                                                coord.timerEngine.repeatMode = repeatMode
                                                coord.timerEngine.startCountdown(preset.durationMs, preset.label)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Spacer(Modifier.height(DynovaSpacing.Space4))
                                        DynovaText(
                                            text = preset.durationText,
                                            style = DynovaTheme.typography.caption,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(DynovaSpacing.Space12))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                            ) {
                                GlassButton(
                                    text = "−5s",
                                    onClick = { customSeconds = (customSeconds - 5).coerceAtLeast(0) }
                                )
                                DynovaText(
                                    text = if (isFa) "$customSeconds ثانیه" else "$customSeconds seconds",
                                    style = DynovaTheme.typography.caption,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                GlassButton(
                                    text = "+5s",
                                    onClick = { customSeconds = (customSeconds + 5).coerceAtMost(55) }
                                )
                            }
                            Spacer(Modifier.height(DynovaSpacing.Space12))
                            RepeatToggle(
                                repeatMode = repeatMode,
                                isFa = isFa,
                                onChanged = {
                                    repeatMode = it
                                    coord.timerEngine.repeatMode = it
                                }
                            )
                            Spacer(Modifier.height(DynovaSpacing.Space12))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                            ) {
                                GlassIconBubble(
                                    icon = DynovaIcons.Minus,
                                    modifier = Modifier.dynovaPressable {
                                        customMinutes = (customMinutes - 1).coerceAtLeast(1)
                                    }
                                )
                                GlassButton(
                                    text = if (customMinutes == 25 && customSeconds == 0) {
                                        if (isFa) "شروع پومودورو ۲۵ دقیقه" else "Start 25m Pomodoro"
                                    } else {
                                        if (isFa) "شروع شمارش معکوس" else "Start Countdown"
                                    },
                                    icon = DynovaIcons.Play,
                                    primary = true,
                                    onClick = {
                                        val lbl = when (if (customSeconds == 0) customMinutes else -1) {
                                            25 -> if (isFa) "پومودورو" else "Pomodoro"
                                            50 -> if (isFa) "تمرکز عمیق" else "Deep Focus"
                                            else -> null
                                        }
                                        coord.timerEngine.startCountdown(customDurationMs, lbl)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                GlassIconBubble(
                                    icon = DynovaIcons.Plus,
                                    modifier = Modifier.dynovaPressable {
                                        customMinutes = (customMinutes + 1).coerceAtMost(180)
                                    }
                                )
                            }
                        } else {
                            GlassButton(
                                text = if (isFa) "شروع کرنومتر" else "Start Stopwatch",
                                icon = DynovaIcons.Play,
                                primary = true,
                                onClick = { coord.timerEngine.startStopwatch() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                        ) {
                            GlassButton(
                                text = when {
                                    currentTimer.isFinished -> if (isFa) "تأیید" else "Done"
                                    currentTimer.isRunning -> if (isFa) "مکث" else "Pause"
                                    else -> if (isFa) "ادامه" else "Resume"
                                },
                                icon = if (currentTimer.isRunning) DynovaIcons.Pause else DynovaIcons.Play,
                                primary = true,
                                onClick = { coord.timerEngine.pauseOrResume() },
                                modifier = Modifier.weight(1f)
                            )
                            if (currentTimer.mode == TimerMode.COUNTDOWN) {
                                GlassButton(
                                    text = "+1m",
                                    icon = DynovaIcons.Plus,
                                    onClick = { coord.timerEngine.addOneMinute() }
                                )
                            } else {
                                GlassButton(
                                    text = if (isFa) "ریست" else "Reset",
                                    icon = DynovaIcons.Refresh,
                                    onClick = { coord.timerEngine.reset() }
                                )
                            }
                            GlassButton(
                                text = if (isFa) "حذف" else "Clear",
                                icon = DynovaIcons.Close,
                                onClick = { coord.timerEngine.stopAndClear() }
                            )
                        }
                    }
                }
            }
        }

        // Multi-Island Settings
        item(key = "multi_island") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "چند فعالیت هم‌زمان (Multi Island)" else "MULTI-ISLAND ENGINE")
                GlassCard {
                    DynovaSettingRow(
                        icon = DynovaIcons.Layers,
                        title = if (isFa) "نمایش هم‌زمان فعالیت‌ها" else "Multi-Activity Capsule",
                        subtitle = if (isFa) "مدیریت دو فعالیت فعال بدون تداخل" else "Coordinate simultaneous music, timers & alerts",
                        active = if (settings.titanium.enabled) settings.titanium.multiIslandEnabled else settings.multiIslandEnabled,
                        trailing = {
                            DynovaToggle(if (settings.titanium.enabled) settings.titanium.multiIslandEnabled else settings.multiIslandEnabled,
                                { c -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(multiIslandEnabled = c)) else it.copy(multiIslandEnabled = c) } } })
                        }
                    )
                    if (if (settings.titanium.enabled) settings.titanium.multiIslandEnabled else settings.multiIslandEnabled) {
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        val styles = listOf(MultiIslandStyle.SPLIT_CAPSULE, MultiIslandStyle.SMART_CYCLE)
                        DynovaSegmentedControl(
                            options = if (isFa) listOf("کپسول دوقلو مایع", "چرخش هوشمند") else listOf("Liquid Split", "Smart Cycle"),
                            selectedIndex = styles.indexOf(if (settings.titanium.enabled) settings.titanium.multiIslandStyle else settings.multiIslandStyle).coerceAtLeast(0),
                            onSelect = { i -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(multiIslandStyle = styles[i])) else it.copy(multiIslandStyle = styles[i]) } } }
                        )
                    }
                    DynovaDivider()
                    DynovaSettingRow(
                        icon = DynovaIcons.VolumeUp,
                        title = if (isFa) "نمایشگر زنده ولوم رسانه (Volume HUD)" else "Live Media Volume HUD",
                        subtitle = if (isFa) "نمایش درصد و نوار شیشه‌ای صدا + سوییچ خروجی هنگام تغییر ولوم" else "Smooth fluid volume bar & instant output switcher on key press",
                        active = settings.volumeHudEnabled,
                        trailing = {
                            DynovaToggle(settings.volumeHudEnabled, { c -> scope.launch { repo.update { it.copy(volumeHudEnabled = c) } } })
                        }
                    )
                    DynovaDivider()
                    DynovaSettingRow(
                        icon = DynovaIcons.Moon,
                        title = if (isFa) "هشدار حالت مزاحم نشوید (Focus / DND)" else "Focus & Do Not Disturb Alert",
                        subtitle = if (isFa) "نمایش ماه بنفش به سبک iOS هنگام فعال/غیرفعال شدن حالت تمرکز" else "Luminous violet crescent pill when toggling system Do Not Disturb",
                        active = if (settings.titanium.enabled) settings.titanium.dndAlertsEnabled else settings.dndAlertsEnabled,
                        trailing = {
                            DynovaToggle(if (settings.titanium.enabled) settings.titanium.dndAlertsEnabled else settings.dndAlertsEnabled,
                                { c -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(dndAlertsEnabled = c)) else it.copy(dndAlertsEnabled = c) } } })
                        }
                    )
                    DynovaDivider()
                    DynovaSettingRow(
                        icon = DynovaIcons.Silent,
                        title = if (isFa) "هشدار حالت صدا (بی‌صدا / لرزش / زنگ)" else "Ringer Profile Alerts (Silent / Vibrate)",
                        subtitle = if (isFa) "نمایش کپسول به سبک Action Button هنگام تغییر حالت زنگ" else "iOS Action-Button style pill when switching sound profile",
                        active = if (settings.titanium.enabled) settings.titanium.ringerAlertsEnabled else settings.ringerAlertsEnabled,
                        trailing = {
                            DynovaToggle(if (settings.titanium.enabled) settings.titanium.ringerAlertsEnabled else settings.ringerAlertsEnabled,
                                { c -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(ringerAlertsEnabled = c)) else it.copy(ringerAlertsEnabled = c) } } })
                        }
                    )
                    DynovaDivider()
                    DynovaSettingRow(
                        icon = DynovaIcons.Flashlight,
                        title = if (isFa) "نمایش زنده چراغ‌قوه در جزیره" else "Live Flashlight Island",
                        subtitle = if (isFa) "نمایش وضعیت روشن بودن چراغ‌قوه با خاموش کردن تک‌ضربه‌ای" else "Active torch indicator with instant 1-tap shutoff",
                        active = if (settings.titanium.enabled) settings.titanium.flashlightActivityEnabled else settings.flashlightActivityEnabled,
                        trailing = {
                            DynovaToggle(if (settings.titanium.enabled) settings.titanium.flashlightActivityEnabled else settings.flashlightActivityEnabled,
                                { c -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(flashlightActivityEnabled = c)) else it.copy(flashlightActivityEnabled = c) } } })
                        }
                    )
                }
            }
        }

        // Quick Actions Studio
        item(key = "quick_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "اقدام‌های سریع (Quick Actions)" else "QUICK ACTIONS")
                GlassCard {
                    // Reference parity: the preview shows the active quick actions as keycap chips
                    // in this page as well. They were previously reachable only from the open island
                    // panel, so this page listed the toggles but never showed what a tap would do.
                    val enabledActions = QuickActionType.entries.filter { it in settings.quickActions }
                    if (enabledActions.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                            enabledActions.forEach { qa ->
                                GlassChip(
                                    label = quickActionTitle(qa, isFa, qaState.flashlightAvailable),
                                    icon = quickActionIcon(qa),
                                    selected = false,
                                    onClick = { coord.triggerQuickAction(qa) }
                                )
                            }
                        }
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                    }
                    val allQa = QuickActionType.entries
                    allQa.forEachIndexed { idx, qa ->
                        if (idx > 0) DynovaDivider()
                        val selected = qa in settings.quickActions
                        val label = quickActionTitle(qa, isFa, qaState.flashlightAvailable)
                        DynovaSettingRow(
                            icon = quickActionIcon(qa),
                            title = label,
                            subtitle = quickActionDetail(qa, isFa, qaState.flashlightAvailable),
                            active = selected,
                            onClick = { coord.triggerQuickAction(qa) },
                            trailing = {
                                DynovaToggle(
                                    checked = selected,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            repo.update { cur ->
                                                val next = if (checked) (cur.quickActions + qa).distinct()
                                                else cur.quickActions - qa
                                                cur.copy(quickActions = next)
                                            }
                                        }
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }

        // Smart Priority Interactive Reorder List (Section 6 & 7.2)
        item(key = "smart_priority") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(
                    title = if (isFa) "ترتیب اولویت هوشمند (Smart Priority)" else "SMART PRIORITY ORDER",
                    trailingText = if (isFa) "بازنشانی" else "RESET",
                    onTrailingClick = { scope.launch { repo.update { current ->
                        if (current.titanium.enabled) current.copy(titanium = current.titanium.copy(priorityOrder = com.dynova.domain.model.TitaniumIslandSettings.defaultTitaniumPriorityOrder()))
                        else current.copy(priorityOrder = com.dynova.domain.model.DynovaSettings.defaultPriorityOrder())
                    } } }
                )
                GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space8)) {
                    val order = if (settings.titanium.enabled) settings.titanium.priorityOrder else settings.priorityOrder
                    order.forEachIndexed { index, cat ->
                        if (index > 0) DynovaDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = DynovaSpacing.Space12),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                        ) {
                            DynovaText(
                                text = String.format(Locale.US, "%02d", index + 1),
                                style = DynovaTheme.typography.labelTabular,
                                color = colors.textHighlight
                            )
                            DynovaText(
                                text = priorityLabel(cat, isFa),
                                style = DynovaTheme.typography.body,
                                color = colors.textHeadline,
                                modifier = Modifier.weight(1f)
                            )
                            if (index > 0) {
                                DynovaIcon(
                                    imageVector = DynovaIcons.ArrowUp,
                                    contentDescription = if (isFa) "انتقال به بالا: ${priorityLabel(cat, true)}" else "Move up: ${priorityLabel(cat, false)}",
                                    size = DynovaSpacing.IconSizeSmall,
                                    tint = colors.iconActive,
                                    modifier = Modifier.dynovaPressable {
                                        scope.launch {
                                            repo.update { cur ->
                                                val m = (if (cur.titanium.enabled) cur.titanium.priorityOrder else cur.priorityOrder).toMutableList()
                                                val from = m.indexOf(cat)
                                                val to = from - 1
                                                if (from < 0 || to !in m.indices) cur else {
                                                    val item = m.removeAt(from); m.add(to, item)
                                                    if (cur.titanium.enabled) cur.copy(titanium = cur.titanium.copy(priorityOrder = m)) else cur.copy(priorityOrder = m)
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                            if (index < order.lastIndex) {
                                Spacer(Modifier.width(DynovaSpacing.Space8))
                                DynovaIcon(
                                    imageVector = DynovaIcons.ArrowDown,
                                    contentDescription = if (isFa) "انتقال به پایین: ${priorityLabel(cat, true)}" else "Move down: ${priorityLabel(cat, false)}",
                                    size = DynovaSpacing.IconSizeSmall,
                                    tint = colors.iconActive,
                                    modifier = Modifier.dynovaPressable {
                                        scope.launch {
                                            repo.update { cur ->
                                                val m = (if (cur.titanium.enabled) cur.titanium.priorityOrder else cur.priorityOrder).toMutableList()
                                                val from = m.indexOf(cat)
                                                val to = from + 1
                                                if (from < 0 || to !in m.indices) cur else {
                                                    val item = m.removeAt(from); m.add(to, item)
                                                    if (cur.titanium.enabled) cur.copy(titanium = cur.titanium.copy(priorityOrder = m)) else cur.copy(priorityOrder = m)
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

        // Live Channel Toggles
        item(key = "channels") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "کانال‌های رویداد" else "EVENT CHANNELS")
                GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space8)) {
                    DynovaSettingRow(
                        icon = DynovaIcons.Phone,
                        title = if (isFa) "تماس‌های ورودی و فعال" else "Incoming & Active Calls",
                        active = if (settings.titanium.enabled) settings.titanium.calls else settings.callsEnabled,
                        trailing = {
                            DynovaToggle(if (settings.titanium.enabled) settings.titanium.calls else settings.callsEnabled,
                                { c -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(calls = c)) else it.copy(callsEnabled = c) } } })
                        }
                    )
                    DynovaDivider()
                    DynovaSettingRow(
                        icon = DynovaIcons.Bolt,
                        title = if (isFa) "وضعیت شارژ و هشدار باتری" else "Battery & Charging Wave",
                        active = if (settings.titanium.enabled) settings.titanium.battery else settings.batteryAlertsEnabled,
                        trailing = {
                            DynovaToggle(if (settings.titanium.enabled) settings.titanium.battery else settings.batteryAlertsEnabled,
                                { c -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(battery = c)) else it.copy(batteryAlertsEnabled = c) } } })
                        }
                    )
                    DynovaDivider()
                    DynovaSettingRow(
                        icon = DynovaIcons.Headphones,
                        title = if (isFa) "اتصال هدفون و بلوتوث" else "Headphones & Bluetooth",
                        active = if (settings.titanium.enabled) settings.titanium.connectivity else settings.connectivityAlertsEnabled,
                        trailing = {
                            DynovaToggle(if (settings.titanium.enabled) settings.titanium.connectivity else settings.connectivityAlertsEnabled,
                                { c -> scope.launch { repo.update { if (it.titanium.enabled) it.copy(titanium = it.titanium.copy(connectivity = c)) else it.copy(connectivityAlertsEnabled = c) } } })
                        }
                    )
                }
            }
        }

        // Test Mode Lab
        item(key = "activities_test_mode") {
            val cinemaRunning by coord.isCinemaRunning.collectAsState()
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

private fun priorityLabel(cat: PriorityCategory, isFa: Boolean): String = when (cat) {
    PriorityCategory.CALL -> if (isFa) "تماس فعال و ورودی" else "Active & Incoming Call"
    PriorityCategory.FINISHING_TIMER -> if (isFa) "تایمر در حال اتمام" else "Finishing Timer"
    PriorityCategory.MUSIC -> if (isFa) "موسیقی در حال پخش" else "Music Playback"
    PriorityCategory.RUNNING_TIMER -> if (isFa) "تایمر و کرنومتر فعال" else "Running Timer"
    PriorityCategory.CONNECTIVITY -> if (isFa) "هدفون و بلوتوث" else "Audio Connectivity"
    PriorityCategory.BATTERY -> if (isFa) "شارژ و باتری" else "Charging & Battery"
    PriorityCategory.NOTIFICATION -> if (isFa) "اعلان برنامه‌ها" else "App Notifications"
}

private fun quickActionTitle(qa: QuickActionType, isFa: Boolean, torchOk: Boolean): String = when (qa) {
    QuickActionType.FLASHLIGHT -> if (isFa) {
        if (torchOk) "چراغ‌قوه" else "چراغ‌قوه (ناموجود)"
    } else {
        if (torchOk) "Flashlight" else "Flashlight (N/A)"
    }
    // Wording follows the preview's Activities page. It is deliberately different from the
    // keycap labels used inside the open island panel (see `quickActionMeta` in the overlay
    // module): the panel has ~70dp per key and needs "تایمر ۵د", this page has a full row.
    QuickActionType.TIMER_5_MIN -> if (isFa) "تایمر ۵ دقیقه" else "5-minute timer"
    QuickActionType.FOCUS_MODE -> if (isFa) "تمرکز دستی" else "Manual focus"
    QuickActionType.OPEN_PLAYER -> if (isFa) "بازکردن پلیر" else "Open player"
    QuickActionType.AUDIO_OUTPUT -> if (isFa) "خروجی صدا" else "Audio output"
    QuickActionType.RINGER_STATUS -> if (isFa) "حالت زنگ" else "Ringer mode"
    QuickActionType.LOCK_SCREEN -> if (isFa) "قفل صفحه" else "Lock screen"
    QuickActionType.SCREENSHOT -> if (isFa) "اسکرین‌شات" else "Screenshot"
    QuickActionType.HIDE_ISLAND -> if (isFa) "پنهان موقت" else "Hide for now"
}

/**
 * The engine each quick action needs, shown under the chip label. The preview puts this in the
 * keycap title; in a full-width row there is room for it, and losing it would hide the fact that
 * lock screen and screenshot depend on the accessibility engine and torch on the camera service.
 */
private fun quickActionDetail(qa: QuickActionType, isFa: Boolean, torchOk: Boolean): String = when (qa) {
    QuickActionType.FLASHLIGHT ->
        if (torchOk) { if (isFa) "دوربین و فلش دستگاه" else "Device camera flash" }
        else { if (isFa) "فلش در دسترس نیست" else "Flash not available" }
    QuickActionType.TIMER_5_MIN -> if (isFa) "شروع فوری تایمر پنج‌دقیقه‌ای" else "Start a five-minute timer"
    QuickActionType.FOCUS_MODE -> if (isFa) "حالت مزاحم نشوید" else "Do not disturb"
    QuickActionType.OPEN_PLAYER -> if (isFa) "باز کردن پلیر موسیقی" else "Open the music player"
    QuickActionType.AUDIO_OUTPUT -> if (isFa) "انتخاب اسپیکر / ایرپاد" else "Speaker or earbuds"
    QuickActionType.RINGER_STATUS -> if (isFa) "چرخش بین صدا، لرزش و بی‌صدا" else "Cycle sound, vibrate, silent"
    QuickActionType.LOCK_SCREEN -> if (isFa) "موتور دسترسی‌پذیری" else "Accessibility engine"
    QuickActionType.SCREENSHOT -> if (isFa) "موتور دسترسی‌پذیری" else "Accessibility engine"
    QuickActionType.HIDE_ISLAND -> if (isFa) "کپسول تا فعالیت بعدی پنهان می‌شود" else "Hide the capsule until the next activity"
}

private fun quickActionIcon(qa: QuickActionType) = when (qa) {
    QuickActionType.FLASHLIGHT -> DynovaIcons.Flashlight
    QuickActionType.TIMER_5_MIN -> DynovaIcons.Timer
    QuickActionType.FOCUS_MODE -> DynovaIcons.Moon
    QuickActionType.OPEN_PLAYER -> DynovaIcons.MusicNote
    QuickActionType.AUDIO_OUTPUT -> DynovaIcons.SpeakerOutput
    QuickActionType.RINGER_STATUS -> DynovaIcons.Volume
    QuickActionType.LOCK_SCREEN -> DynovaIcons.LockScreen
    QuickActionType.SCREENSHOT -> DynovaIcons.Screenshot
    QuickActionType.HIDE_ISLAND -> DynovaIcons.EyeOff
}

// ============================================================================
// 6. CUSTOMIZATION SCREEN (Geometry + Cutout + Gestures + Haptics)
// ============================================================================

private enum class GestureSlot {
    SHORT_TAP, LONG_PRESS, SWIPE_LEFT, SWIPE_RIGHT, SWIPE_UP
}

@Composable
internal fun CustomizationScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp,
    onBack: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenOverlaySettings: () -> Unit = {}
) {
    val coord = deps.coordinator
    val repo = coord.settingsRepository
    val settings by repo.settings.collectAsState()
    val permissions by deps.permissionRepository.permissions.collectAsState()
    val health by coord.diagnostics.health.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian

    var editingSlot by remember { mutableStateOf<GestureSlot?>(null) }
    BackHandler(enabled = editingSlot != null) { editingSlot = null }

    Box {
        Box(
            modifier = if (editingSlot != null) {
                Modifier.dynovaBackdropBlur((DynovaTheme.glass.effectiveBlurDp * 0.45f).dp)
            } else {
                Modifier
            }
        ) {
        DynovaPageColumn(
            title = if (isFa) "موتورها و شخصی‌سازی کپسول" else "Engines & Customization",
            subtitle = if (isFa) "موتور نوار وضعیت، هندسه میلی‌متری و ژست‌های حرکتی" else "Multi-engine status-bar mode, geometry & gesture mapping",
            bottomInset = bottomInset,
            onBack = onBack,
            trailingHeader = {
                GlassIconBubble(
                    icon = DynovaIcons.Refresh,
                    modifier = Modifier.dynovaPressable { scope.launch { repo.resetGeometry() } }
                )
            }
        ) {
            // Reference parity (dynova-preview.html StudioScreens::CustomizationScreen): the screen opens
            // with a gesture map — every configured gesture with the action actually bound to it.
            item(key = "gesture_map") {
                val slots = listOf(
                    Triple(if (isFa) "لمس کوتاه" else "Short tap", DynovaIcons.Move, settings.shortTapAction),
                    Triple(if (isFa) "لمس طولانی" else "Long press", DynovaIcons.Lock, settings.longPressAction),
                    Triple(if (isFa) "کشیدن به چپ" else "Swipe left", DynovaIcons.ChevronLeft, settings.swipeLeftAction),
                    Triple(if (isFa) "کشیدن به راست" else "Swipe right", DynovaIcons.ChevronRight, settings.swipeRightAction),
                    Triple(if (isFa) "کشیدن به بالا" else "Swipe up", DynovaIcons.ChevronUp, settings.swipeUpAction)
                )
                val mapped = slots.count { (_, _, action) -> action != GestureAction.NONE }
                val fraction = mapped.toFloat() / slots.size
                GlassHeroCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
                            DynovaText(if (isFa) "نقشهٔ ژست‌ها" else "Gesture map",
                                style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                            DynovaText("$mapped / ${slots.size} ${if (isFa) "ژست فعال" else "gestures bound"}",
                                style = DynovaTheme.typography.title, color = colors.textHeadline, maxLines = 1)
                        }
                        DynovaRadialProgressRing(progress = fraction, color = DynovaPreviewAccents.Privacy,
                            size = 62.dp, strokeWidth = 4.dp) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                DynovaText("${(fraction * 100).roundToInt()}", style = DynovaTheme.typography.labelTabular,
                                    color = colors.textHeadline, maxLines = 1)
                                DynovaText("%", style = DynovaTheme.typography.caption,
                                    color = colors.textSecondary, maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    slots.forEachIndexed { index, (gesture, icon, action) ->
                        if (index > 0) DynovaDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = DynovaSpacing.Space8),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                            DynovaIcon(imageVector = icon, contentDescription = null, size = 13.dp,
                                tint = colors.iconInactive)
                            DynovaText(gesture, style = DynovaTheme.typography.label, color = colors.textSecondary,
                                modifier = Modifier.weight(1f), maxLines = 1)
                            DynovaText(gestureActionLabel(action, isFa), style = DynovaTheme.typography.label,
                                color = if (action == GestureAction.NONE) colors.textSecondary else colors.textHeadline,
                                maxLines = 1)
                        }
                    }
                }
            }
            // Multi-Engine Window & Status Bar Studio (v4.0)
            item(key = "multi_engine_selector") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(
                        title = if (isFa) "موتور نمایش و نوار وضعیت (MULTI-ENGINE)" else "OVERLAY ENGINE & STATUS BAR"
                    )
                    GlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                            DynovaText(
                                text = if (isFa) "انتخاب موتور پنجره شناور" else "Window Engine Architecture",
                                style = DynovaTheme.typography.body,
                                color = colors.textHeadline
                            )
                            val engineModes = listOf(
                                OverlayEngineMode.HYBRID_AUTO,
                                OverlayEngineMode.SUPER_STATUS_BAR,
                                OverlayEngineMode.FLOATING_SAFE
                            )
                            DynovaSegmentedControl(
                                options = if (isFa) listOf("خودکار", "سوپر W1", "ایمن W2")
                                else listOf("Hybrid", "Super W1", "Safe W2"),
                                selectedIndex = engineModes.indexOf(settings.overlayEngineMode).coerceAtLeast(0),
                                onSelect = { idx ->
                                    scope.launch { repo.update { it.copy(overlayEngineMode = engineModes[idx]) } }
                                }
                            )
                            val engineExplanation = when (settings.overlayEngineMode) {
                                OverlayEngineMode.HYBRID_AUTO -> if (isFa) {
                                    "خودکار: اگر سرویس دسترس‌پذیری متصل باشد از W1 استفاده می‌شود؛ در غیر این صورت با مجوز شناور، W2 زیر نوار وضعیت قرار می‌گیرد."
                                } else {
                                    "Automatic: uses W1 when accessibility is connected; otherwise W2 appears below the status bar if overlay permission is granted."
                                }
                                OverlayEngineMode.SUPER_STATUS_BAR -> if (isFa) {
                                    "موتور W1 از پنجره دسترس‌پذیری استفاده می‌کند. جایگاه و هم‌پوشانی دقیق به گوشی و نسخه اندروید بستگی دارد."
                                } else {
                                    "W1 uses an accessibility window. Exact placement and layering depend on the device and Android version."
                                }
                                OverlayEngineMode.FLOATING_SAFE -> if (isFa) {
                                    "موتور ایمن W2: بدون نیاز به سرویس دسترسی‌پذیری؛ کپسول به صورت هوشمند زیر نوار وضعیت تراز می‌شود تا ساعت و وای‌فای هرگز روی آن نیفتند."
                                } else {
                                    "W2 Safe Engine: Zero Accessibility needed; automatically docks 4dp below the status bar so Clock and Wi-Fi stay visible and never overlap."
                                }
                            }
                            DynovaText(
                                text = engineExplanation,
                                style = DynovaTheme.typography.caption,
                                color = colors.textSecondary
                            )

                            if (!permissions.accessibilityOverlayConnected &&
                                settings.overlayEngineMode != OverlayEngineMode.FLOATING_SAFE
                            ) {
                                GlassButton(
                                    text = if (isFa) "فعال‌سازی موتور سوپر W1 (روی ساعت و وای‌فای)"
                                    else "Enable W1 Super Engine (Above Status Bar)",
                                    icon = DynovaIcons.Sparkle,
                                    primary = true,
                                    onClick = onOpenAccessibilitySettings,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else if (!permissions.overlayGranted &&
                                settings.overlayEngineMode == OverlayEngineMode.FLOATING_SAFE
                            ) {
                                GlassButton(
                                    text = if (isFa) "اعطای مجوز موتور ایمن W2" else "Grant W2 Safe Overlay",
                                    icon = DynovaIcons.Island,
                                    primary = true,
                                    onClick = onOpenOverlaySettings,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            DynovaDivider()
                            DynovaText(
                                text = if (isFa) "جایگاه نسبت به ساعت و وای‌فای" else "Status Bar Placement",
                                style = DynovaTheme.typography.body,
                                color = colors.textHeadline
                            )
                            val placements = listOf(
                                StatusBarPlacement.COVER_STATUS_BAR,
                                StatusBarPlacement.BELOW_STATUS_BAR
                            )
                            DynovaSegmentedControl(
                                options = if (isFa) listOf("پوشش روی نوار وضعیت", "زیر نوار وضعیت")
                                else listOf("Cover Status Bar", "Below Status Bar"),
                                selectedIndex = placements.indexOf(settings.statusBarPlacement).coerceAtLeast(0),
                                onSelect = { idx ->
                                    scope.launch { repo.update { it.copy(statusBarPlacement = placements[idx]) } }
                                }
                            )
                        }
                    }
                }
            }

            item(key = "geometry") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(
                        title = if (isFa) "ابعاد کپسول (عرض و ارتفاع)" else "CAPSULE WIDTH & HEIGHT",
                        trailingText = if (isFa) "بازنشانی" else "RESET",
                        onTrailingClick = { scope.launch { repo.resetGeometry() } }
                    )
                    GlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)) {
                            DynovaSlider(
                                icon = DynovaIcons.Island,
                                title = if (isFa) "عرض کپسول فعال (Compact Width)" else "Active Capsule Width",
                                subtitle = if (isFa) "هنگام پخش موسیقی، تماس، تایمر و اعلان" else "Width during music, calls, timers & alerts",
                                valueText = "\u2066${(settings.compactWidthDp * settings.compactWidthScale).roundToInt()} dp\u2069",
                                value = settings.compactWidthDp.toFloat(),
                                valueRange = 132f..360f,
                                onValueChange = { v ->
                                    scope.launch {
                                        repo.update { it.copy(compactWidthDp = v.roundToInt(), compactWidthScale = 1.0f) }
                                    }
                                }
                            )
                            DynovaDivider()
                            DynovaSlider(
                                title = if (isFa) "عرض حالت آماده‌باش (Idle Width)" else "Idle Capsule Width",
                                subtitle = if (isFa) "پیش‌فرض کالیبره: 122dp (مشابه iPhone 16 Pro)" else "Calibrated default: 122dp (iPhone 16 Pro proportion)",
                                valueText = "\u2066${(settings.idleWidthDp * settings.compactWidthScale).roundToInt()} dp\u2069",
                                value = settings.idleWidthDp.toFloat(),
                                valueRange = 72f..260f,
                                onValueChange = { v ->
                                    scope.launch {
                                        repo.update { it.copy(idleWidthDp = v.roundToInt(), compactWidthScale = 1.0f) }
                                    }
                                }
                            )
                            DynovaDivider()
                            DynovaSlider(
                                title = if (isFa) "ارتفاع کپسول (Compact Height)" else "Compact Capsule Height",
                                subtitle = if (isFa) "پیش‌فرض سخت‌افزاری: 36dp (قابل تنظیم 28 تا 64)" else "Hardware default: 36dp (range 28–64dp)",
                                valueText = "\u2066${settings.compactHeightDp} dp\u2069",
                                value = settings.compactHeightDp.toFloat(),
                                valueRange = 28f..64f,
                                onValueChange = { v -> scope.launch { repo.update { it.copy(compactHeightDp = v.roundToInt()) } } }
                            )
                            DynovaDivider()
                            DynovaSlider(
                                title = if (isFa) "فاصله ایمن لنز دوربین وسط (Cutout Gap)" else "Center Camera Lens Safe Gap",
                                subtitle = if (isFa) "جلوگیری از افتادن متن روی حفره دوربین (0 برای دوربین گوشه)" else "Keeps compact content clear of punch-hole (0 for corner lens)",
                                valueText = "\u2066${settings.cutoutSafeGapDp} dp\u2069",
                                value = settings.cutoutSafeGapDp.toFloat(),
                                valueRange = 0f..72f,
                                onValueChange = { v -> scope.launch { repo.update { it.copy(cutoutSafeGapDp = v.roundToInt()) } } }
                            )
                            // Reference parity: the preview states that the panel sizes itself to the
                            // activity's content rather than to one fixed geometry. Android already
                            // stores per-activity sizes in `sizedActivityVisualProfiles`, so this is a
                            // description of real behaviour, not a new switch.
                            DynovaDivider()
                            DynovaText(
                                if (isFa) "اندازهٔ خودکار مخصوص هر فعالیت" else "Adaptive per-activity sizing",
                                style = DynovaTheme.typography.body, color = colors.textHeadline
                            )
                            DynovaText(
                                if (isFa) "هر فعالیت با یک ضربه مستقیم در پهنا، ارتفاع و گردی گوشهٔ مورد نیاز محتوای خودش باز می‌شود؛ نه بزرگ‌تر و نه کوچک‌تر."
                                else "Each activity opens from a single tap at exactly the width, height and corner radius its own content needs — never larger, never smaller.",
                                style = DynovaTheme.typography.caption, color = colors.textSecondary
                            )
                            DynovaDivider()
                            DynovaSlider(
                                title = if (isFa) "عرض پنل بازشده (Expanded Width)" else "Expanded Panel Width",
                                subtitle = if (isFa) "درصد از کل عرض صفحه نمایش گوشی" else "Percentage of phone screen width",
                                valueText = "\u2066${(settings.expandedWidthFraction * 100).roundToInt()}%\u2069",
                                value = settings.expandedWidthFraction,
                                valueRange = 0.80f..0.98f,
                                onValueChange = { v -> scope.launch { repo.update { it.copy(expandedWidthFraction = v) } } }
                            )
                            DynovaDivider()
                            DynovaSlider(
                                title = if (isFa) "ارتفاع پنل بازشده (Expanded Height)" else "Expanded Panel Height",
                                subtitle = if (isFa) "حداقل ارتفاع پنل در حالت باز" else "Minimum panel height when expanded",
                                valueText = "\u2066${settings.expandedMinHeightDp} dp\u2069",
                                value = settings.expandedMinHeightDp.toFloat(),
                                valueRange = 152f..288f,
                                onValueChange = { v -> scope.launch { repo.update { it.copy(expandedMinHeightDp = v.roundToInt()) } } }
                            )
                        }
                    }
                }
            }

            item(key = "position_behavior") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(title = if (isFa) "موقعیت دوربین و رفتار نمایش" else "POSITION & IDLE BEHAVIOR")
                    GlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)) {
                            DynovaSlider(
                                icon = DynovaIcons.Move,
                                title = if (isFa) "جابه‌جایی افقی (X Offset)" else "Horizontal Offset (X)",
                                valueText = "\u2066${settings.offsetXDp} dp\u2069",
                                value = settings.offsetXDp.toFloat(),
                                valueRange = -120f..120f,
                                onValueChange = { v -> scope.launch { repo.update { it.copy(offsetXDp = v.roundToInt()) } } }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                            ) {
                                GlassChip(
                                    label = "-1 dp",
                                    selected = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = { scope.launch { repo.update { it.copy(offsetXDp = (it.offsetXDp - 1).coerceIn(-120, 120)) } } }
                                )
                                GlassChip(
                                    label = if (isFa) "مرکز (0)" else "Center (0)",
                                    selected = settings.offsetXDp == 0,
                                    modifier = Modifier.weight(1f),
                                    onClick = { scope.launch { repo.update { it.copy(offsetXDp = 0) } } }
                                )
                                GlassChip(
                                    label = "+1 dp",
                                    selected = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = { scope.launch { repo.update { it.copy(offsetXDp = (it.offsetXDp + 1).coerceIn(-120, 120)) } } }
                                )
                            }
                            DynovaDivider()
                            DynovaSlider(
                                title = if (isFa) "جابه‌جایی عمودی (Y Offset)" else "Vertical Offset (Y)",
                                valueText = "\u2066${settings.offsetYDp} dp\u2069",
                                value = settings.offsetYDp.toFloat(),
                                valueRange = -32f..120f,
                                onValueChange = { v -> scope.launch { repo.update { it.copy(offsetYDp = v.roundToInt()) } } }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                            ) {
                                GlassChip(
                                    label = "-1 dp",
                                    selected = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = { scope.launch { repo.update { it.copy(offsetYDp = (it.offsetYDp - 1).coerceIn(-32, 120)) } } }
                                )
                                GlassChip(
                                    label = "0 dp",
                                    selected = settings.offsetYDp == 0,
                                    modifier = Modifier.weight(1f),
                                    onClick = { scope.launch { repo.update { it.copy(offsetYDp = 0) } } }
                                )
                                GlassChip(
                                    label = "+1 dp",
                                    selected = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = { scope.launch { repo.update { it.copy(offsetYDp = (it.offsetYDp + 1).coerceIn(-32, 120)) } } }
                                )
                            }
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.Timer,
                                title = if (isFa) "نمایش ساعت در حالت آماده‌باش" else "Show Clock When Idle",
                                subtitle = if (isFa) "نمایش ساعت دقیق با ارقام هم‌عرض داخل کپسول" else "Crisp tabular time inside idle capsule",
                                active = settings.showClockWhenIdle,
                                trailing = {
                                    DynovaToggle(settings.showClockWhenIdle, { c -> scope.launch { repo.update { it.copy(showClockWhenIdle = c) } } })
                                }
                            )
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.EyeOff,
                                title = if (isFa) "مخفی‌سازی خودکار هنگام بیکاری" else "Auto-Hide When Idle",
                                subtitle = if (isFa) "ظاهر شدن کپسول فقط هنگام موسیقی، تماس، تایمر یا اعلان" else "Appear automatically only on active events",
                                active = settings.autoHideWhenIdle,
                                trailing = {
                                    DynovaToggle(settings.autoHideWhenIdle, { c -> scope.launch { repo.update { it.copy(autoHideWhenIdle = c) } } })
                                }
                            )
                            DynovaDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                                DynovaText(
                                    text = if (isFa) "جمع‌شدن خودکار پنل باز" else "Auto-collapse expanded panel",
                                    style = DynovaTheme.typography.body,
                                    color = colors.textHeadline
                                )
                                val collapseOptions = listOf(5, 8, 12, 0)
                                DynovaSegmentedControl(
                                    options = if (isFa) listOf("۵ ثانیه", "۸ ثانیه", "۱۲ ثانیه", "خاموش") else listOf("5s", "8s", "12s", "Off"),
                                    selectedIndex = collapseOptions.indexOf(settings.autoCollapseExpandedSeconds).coerceAtLeast(0),
                                    onSelect = { index -> scope.launch { repo.update { it.copy(autoCollapseExpandedSeconds = collapseOptions[index]) } } }
                                )
                            }
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.Eye,
                                title = if (isFa) "تطبیق خودکار با بریدگی دوربین" else "Auto Camera Cutout Alignment",
                                subtitle = if (health.cutoutDetected) {
                                    if (isFa) "بریدگی دوربین شناسایی شد (Top: ${health.cutoutTopHeightPx}px)"
                                    else "Display cutout detected (Top: ${health.cutoutTopHeightPx}px)"
                                } else {
                                    if (isFa) "تراز مرکزی بالای صفحه" else "Top-center automatic alignment"
                                },
                                active = settings.autoDetectCutout,
                                trailing = {
                                    DynovaToggle(settings.autoDetectCutout, { c -> scope.launch { repo.update { it.copy(autoDetectCutout = c) } } })
                                }
                            )
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.Move,
                                title = if (isFa) "جابه‌جایی آزاد با کشیدن" else "Drag Capsule to Reposition",
                                active = settings.allowDragToMove,
                                trailing = {
                                    DynovaToggle(settings.allowDragToMove, { c -> scope.launch { repo.update { it.copy(allowDragToMove = c) } } })
                                }
                            )
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.Island,
                                title = if (isFa) "نمایش در حالت افقی (Landscape)" else "Show in Landscape Orientation",
                                active = settings.supportLandscape,
                                trailing = {
                                    DynovaToggle(settings.supportLandscape, { c -> scope.launch { repo.update { it.copy(supportLandscape = c) } } })
                                }
                            )
                        }
                    }
                }
            }

            // Haptics & Gesture Sensitivity
            item(key = "gestures") {
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                    DynovaSectionHeader(title = if (isFa) "ژست‌های سفارشی و بازخورد لمسی" else "GESTURES & HAPTIC PHYSICS")
                    GlassCard {
                        DynovaSettingRow(
                            icon = DynovaIcons.Sparkle,
                            title = if (isFa) "بازخورد لمسی (Haptics)" else "Tactile Haptic Feedback",
                            subtitle = if (isFa) "هماهنگ با تنظیمات لرزش سیستم اندروید" else "Respects Android system haptic preferences",
                            active = settings.hapticsEnabled,
                            trailing = {
                                DynovaToggle(settings.hapticsEnabled, { c -> scope.launch { repo.update { it.copy(hapticsEnabled = c) } } })
                            }
                        )
                        DynovaDivider()
                        Spacer(Modifier.height(DynovaSpacing.Space12))
                        DynovaText(
                            text = if (isFa) "حساسیت تشخیص ژست (Gesture Sensitivity)" else "Gesture Sensitivity",
                            style = DynovaTheme.typography.body,
                            color = colors.textHeadline
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        val sens = listOf(GestureSensitivity.LOW, GestureSensitivity.NORMAL, GestureSensitivity.HIGH)
                        DynovaSegmentedControl(
                            options = if (isFa) listOf("کم", "استاندارد", "زیاد") else listOf("Low", "Normal", "High"),
                            selectedIndex = sens.indexOf(settings.gestureSensitivity).coerceAtLeast(0),
                            onSelect = { i -> scope.launch { repo.update { it.copy(gestureSensitivity = sens[i]) } } }
                        )
                        Spacer(Modifier.height(DynovaSpacing.Space12))

                        DynovaSettingRow(
                            icon = DynovaIcons.Sliders,
                            title = if (isFa) "لمس کوتاه" else "Short tap",
                            subtitle = if (isFa) "باز یا بسته‌کردن پنل مخصوص فعالیت" else "Open or close the current activity panel"
                        )
                        val mappings = listOf(
                            Triple(GestureSlot.LONG_PRESS, if (isFa) "لمس طولانی" else "Long Press", settings.longPressAction),
                            Triple(GestureSlot.SWIPE_LEFT, if (isFa) "کشیدن به چپ" else "Swipe Left", settings.swipeLeftAction),
                            Triple(GestureSlot.SWIPE_RIGHT, if (isFa) "کشیدن به راست" else "Swipe Right", settings.swipeRightAction),
                            Triple(GestureSlot.SWIPE_UP, if (isFa) "کشیدن به بالا" else "Swipe Up", settings.swipeUpAction)
                        )
                        mappings.forEach { (slot, title, act) ->
                            DynovaDivider()
                            DynovaSettingRow(
                                icon = DynovaIcons.Sliders,
                                title = title,
                                subtitle = gestureActionLabel(act, isFa),
                                onClick = { editingSlot = slot },
                                trailing = {
                                    DynovaIcon(
                                        if (isFa) DynovaIcons.ChevronLeft else DynovaIcons.ChevronRight,
                                        null,
                                        size = DynovaSpacing.IconSizeSmall,
                                        tint = colors.iconInactive
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
        }

        // Gesture Action Selector Sheet
        val slot = editingSlot
        DynovaModalSheet(
            visible = slot != null,
            title = if (isFa) "انتخاب عملکرد ژست" else "Assign Gesture Action",
            onDismiss = { editingSlot = null }
        ) {
            if (slot != null) {
                val options = listOf(
                    GestureAction.EXPAND_OR_COLLAPSE,
                    GestureAction.OPEN_INTERACTIVE,
                    GestureAction.SHOW_QUICK_ACTIONS,
                    GestureAction.EXPAND_NOTIFICATIONS,
                    GestureAction.OPEN_SOURCE_APP,
                    GestureAction.MEDIA_PLAY_PAUSE,
                    GestureAction.MEDIA_NEXT,
                    GestureAction.MEDIA_PREVIOUS,
                    GestureAction.SWITCH_ACTIVITY,
                    GestureAction.DISMISS_OR_COLLAPSE,
                    GestureAction.HIDE_TEMPORARILY,
                    GestureAction.NONE
                )
                Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                    options.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                        ) {
                            pair.forEach { act ->
                                val currentAct = when (slot) {
                                    GestureSlot.SHORT_TAP -> settings.shortTapAction
                                    GestureSlot.LONG_PRESS -> settings.longPressAction
                                    GestureSlot.SWIPE_LEFT -> settings.swipeLeftAction
                                    GestureSlot.SWIPE_RIGHT -> settings.swipeRightAction
                                    GestureSlot.SWIPE_UP -> settings.swipeUpAction
                                }
                                GlassChip(
                                    label = gestureActionLabel(act, isFa),
                                    selected = act == currentAct,
                                    onClick = {
                                        scope.launch {
                                            repo.update { s ->
                                                when (slot) {
                                                    GestureSlot.SHORT_TAP -> s.copy(shortTapAction = act)
                                                    GestureSlot.LONG_PRESS -> s.copy(longPressAction = act)
                                                    GestureSlot.SWIPE_LEFT -> s.copy(swipeLeftAction = act)
                                                    GestureSlot.SWIPE_RIGHT -> s.copy(swipeRightAction = act)
                                                    GestureSlot.SWIPE_UP -> s.copy(swipeUpAction = act)
                                                }
                                            }
                                        }
                                        editingSlot = null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Wording is taken verbatim from the preview (StudioScreens::gestureActionLabel), so the same
 * gesture reads the same in both. `OPEN_INTERACTIVE` is the one Kotlin-only behaviour: the preview
 * calls it "Smart Action (Reply / Volume)" because it opens a contextual sheet, so the label says
 * what it will actually do instead of naming the panel.
 */
private fun gestureActionLabel(action: GestureAction, isFa: Boolean): String = when (action) {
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

// ============================================================================
// 7. PERMISSIONS SCREEN (Official, Transparent, Minimal Android Permissions)
// ============================================================================

@Composable
internal fun PermissionsScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp,
    onBack: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenAppDetailsSettings: () -> Unit = {},
    onOpenOverlaySettings: () -> Unit,
    onOpenListenerSettings: () -> Unit,
    onRequestPostNotif: () -> Unit,
    onRequestBluetooth: () -> Unit,
    onRequestCallPermissions: () -> Unit = {},
    onOpenBatterySettings: () -> Unit
) {
    val perm by deps.permissionRepository.permissions.collectAsState()
    val repo = deps.coordinator.settingsRepository
    val settings by repo.settings.collectAsState()
    val attached by DynovaOverlayRuntime.activeEngine.collectAsState()
    val superWindowFailed by DynovaOverlayRuntime.superWindowFailed.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var showAdvanced by remember { mutableStateOf(false) }
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian
    val state = statusBarIntegration(settings.islandEnabled, perm.accessibilityOverlayEnabled,
        perm.accessibilityOverlayConnected, settings.overlayEngineMode, settings.statusBarPlacement, attached, superWindowFailed)
    val stateText = when (state) {
        StatusBarIntegration.DISABLED -> if (isFa) "جزیره خاموش است" else "Island is off"
        StatusBarIntegration.ACCESS_REQUIRED -> if (isFa) "دسترسی‌پذیری را فعال کنید" else "Enable accessibility"
        StatusBarIntegration.DISCONNECTED -> if (isFa) "در تنظیمات روشن است، اما سرویس متصل نیست" else "Enabled in settings, but service disconnected"
        StatusBarIntegration.SAFE_ENGINE_SELECTED -> if (isFa) "حالت ایمن انتخاب شده؛ جزیره زیر نوار وضعیت است" else "Safe mode selected; island is below the status bar"
        StatusBarIntegration.SUPER_WINDOW_FAILED -> if (isFa) {
            if (attached == com.dynova.overlay.ActiveOverlayEngine.FLOATING_SAFE) "پنجرهٔ دسترس‌پذیری متصل نشد؛ حالت پشتیبان فعال است"
            else "پنجرهٔ دسترس‌پذیری متصل نشد؛ مجوز نمایش شناور را بررسی کنید"
        } else if (attached == com.dynova.overlay.ActiveOverlayEngine.FLOATING_SAFE) "Accessibility window failed; fallback is attached"
            else "Accessibility window failed; check display-over-apps access"
        StatusBarIntegration.BELOW_SELECTED -> if (isFa) "جایگاه زیر نوار وضعیت انتخاب شده" else "Below-status-bar placement selected"
        StatusBarIntegration.WINDOW_PENDING -> if (isFa) "سرویس متصل است؛ پنجره هنوز آماده نیست" else "Service connected; window not attached yet"
        StatusBarIntegration.ACTIVE -> if (isFa) "پنجره دسترسی‌پذیری متصل است" else "Accessibility window attached"
    }

    DynovaPageColumn(
        title = if (isFa) "دسترسی‌ها" else "Permissions",
        subtitle = if (isFa) "فقط دسترسی‌های موردنیاز را فعال کنید" else "Enable only the access you need",
        bottomInset = bottomInset, onBack = onBack,
        trailingHeader = {
            GlassIconBubble(icon = DynovaIcons.Refresh,
                modifier = Modifier.dynovaPressable { deps.permissionRepository.refresh() })
        }
    ) {
        // Reference parity (dynova-preview.html StudioScreens::PermissionsScreen): the screen opens
        // with an island-readiness hero — a gauge over the real permission set, the wired state
        // sentence, and a "n of 6 steps" line. It reports configuration only, never a health score.
        item(key = "island_readiness") {
            val steps = listOf(
                perm.anyOverlayReady,
                settings.islandEnabled,
                perm.accessibilityOverlayConnected,
                settings.overlayEngineMode != OverlayEngineMode.SUPER_STATUS_BAR ||
                    settings.statusBarPlacement == StatusBarPlacement.COVER_STATUS_BAR,
                perm.notificationListenerConnected,
                perm.readPhoneStateGranted && perm.answerPhoneCallsGranted
            )
            val done = steps.count { it }
            val fraction = done.toFloat() / steps.size
            GlassHeroCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
                        DynovaText(if (isFa) "آمادگی جزیره" else "Island readiness",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                        DynovaText(stateText, style = DynovaTheme.typography.body, color = colors.textHeadline, maxLines = 2)
                        DynovaText("${done} / ${steps.size} ${if (isFa) "مرحله" else "steps"}",
                            style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 1)
                    }
                    DynovaRadialProgressRing(
                        progress = fraction,
                        color = if (done == steps.size) DynovaIslandSignals.Emerald else DynovaIslandSignals.Amber,
                        size = 62.dp, strokeWidth = 4.dp
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DynovaText("${(fraction * 100).roundToInt()}", style = DynovaTheme.typography.labelTabular,
                                color = colors.textHeadline, maxLines = 1)
                            DynovaText("%", style = DynovaTheme.typography.caption,
                                color = colors.textSecondary, maxLines = 1)
                        }
                    }
                }
            }
        }
        item(key = "placement_status") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (isFa) "۱. جایگاه جزیره" else "1. ISLAND POSITION")
                GlassCard {
                    DynovaText(stateText, modifier = Modifier.testTag("permission_placement_state"), style = DynovaTheme.typography.title, color = colors.textHeadline)
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    DynovaText(
                        text = if (isFa) "برای قرارگیری روی نوار وضعیت، سرویس دسترس‌پذیری باید واقعاً متصل باشد. نمایش دقیق به سازنده و تنظیمات گوشی بستگی دارد."
                        else "To position over the status bar, the accessibility service must actually be connected. Exact placement depends on your device.",
                        style = DynovaTheme.typography.label, color = colors.textSecondary)
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    GlassButton(text = if (isFa) "تنظیم جایگاه روی نوار وضعیت" else "Set position over status bar",
                        icon = DynovaIcons.Island, primary = true, modifier = Modifier.fillMaxWidth(),
                        onClick = { scope.launch { repo.update { it.copy(
                            overlayEngineMode = OverlayEngineMode.HYBRID_AUTO,
                            statusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR,
                            autoDetectCutout = true, offsetYDp = 0) } } })
                    Spacer(Modifier.height(DynovaSpacing.Space12))
                    DynovaText(
                        if (isFa) "تنظیم دقیق دوربین: اگر جزیره پایین است، بالا را بزنید؛ دوربین در مرکز بخش مشکی قرار بگیرد. مقدار: ${settings.offsetYDp} dp"
                        else "Camera alignment: if the island is too low, tap Up until the camera is centered in black. Offset: ${settings.offsetYDp} dp",
                        style = DynovaTheme.typography.label, color = colors.textSecondary)
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                        GlassChip(label = if (isFa) "بالا −۱" else "Up −1", selected = false,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { repo.update { it.copy(offsetYDp = (it.offsetYDp - 1).coerceIn(-32, 120)) } } })
                        GlassChip(label = if (isFa) "بازنشانی" else "Reset", selected = settings.offsetYDp == 0,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { repo.update { it.copy(offsetYDp = 0) } } })
                        GlassChip(label = if (isFa) "پایین +۱" else "Down +1", selected = false,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { repo.update { it.copy(offsetYDp = (it.offsetYDp + 1).coerceIn(-32, 120)) } } })
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    GlassButton(text = if (isFa) "بازکردن دسترس‌پذیری سیستم" else "Open accessibility settings",
                        icon = DynovaIcons.ExternalLink, modifier = Modifier.fillMaxWidth(), onClick = onOpenAccessibilitySettings)
                    if (state == StatusBarIntegration.SUPER_WINDOW_FAILED) {
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        GlassButton(text = if (isFa) "فعال‌سازی مجوز نمایش شناور" else "Allow display over apps",
                            icon = DynovaIcons.ExternalLink, modifier = Modifier.fillMaxWidth(), onClick = onOpenOverlaySettings)
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        GlassButton(text = if (isFa) "تلاش دوباره برای پنجرهٔ نوار وضعیت" else "Retry status-bar window",
                            icon = DynovaIcons.Refresh, modifier = Modifier.fillMaxWidth(),
                            onClick = { DynovaOverlayRuntime.retrySuperWindow(context) })
                    }
                    if (state == StatusBarIntegration.DISCONNECTED) {
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        DynovaText(if (isFa) "در تنظیمات سیستم، DYNOVA را یک‌بار خاموش و دوباره روشن کنید؛ سپس به برنامه برگردید. اگر دوباره قطع شد، تنظیمات باتری را بررسی کنید."
                            else "In system settings, turn DYNOVA off and on again, then return. If it disconnects again, check battery settings.",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    }
                }
            }
        }
        item(key = "listener") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (isFa) "۲. موسیقی و اعلان‌ها" else "2. MUSIC & NOTIFICATIONS")
                PermissionDetailCard(icon = DynovaIcons.Bell,
                    title = if (isFa) "دسترسی به اعلان‌ها" else "Notification access",
                    description = if (perm.notificationListenerEnabled && !perm.notificationListenerConnected) {
                        if (isFa) "در تنظیمات روشن است، اما اتصال برقرار نیست." else "Enabled in settings, but not connected."
                    } else if (isFa) "برای نمایش اعلان‌ها و کنترل موسیقی لازم است." else "Needed for notifications and music controls.",
                    granted = perm.notificationListenerEnabled && perm.notificationListenerConnected,
                    buttonLabel = if (perm.notificationListenerEnabled && !perm.notificationListenerConnected) {
                        if (isFa) "تلاش برای اتصال مجدد" else "Reconnect"
                    } else if (isFa) "بازکردن تنظیمات اعلان" else "Open notification access",
                    onAction = { if (perm.notificationListenerEnabled && !perm.notificationListenerConnected)
                        deps.coordinator.notificationEngine.requestListenerRebind() else onOpenListenerSettings() }, isFa = isFa)
            }
        }
        item(key = "cellular_calls") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                DynovaSectionHeader(title = if (isFa) "۳. تماس سیم‌کارت" else "3. CELLULAR CALLS")
                PermissionDetailCard(icon = DynovaIcons.Phone,
                    title = if (isFa) "تشخیص و پاسخ تماس" else "Detect and answer calls",
                    description = if (isFa) "اختیاری؛ بدون تغییر تلفن پیش‌فرض. وضعیت تماس خوانده می‌شود، نه شماره یا تاریخچه. رد تماس بدون اقدام امن از برنامهٔ تلفن انجام می‌شود."
                        else "Optional; keeps your phone app. Reads call state, not number or history. When no safe decline action is provided, use the phone app.",
                    granted = perm.readPhoneStateGranted && perm.answerPhoneCallsGranted,
                    buttonLabel = if (isFa) "درخواست دسترسی تماس" else "Grant call permissions",
                    onAction = onRequestCallPermissions, isFa = isFa)
            }
        }
        item(key = "advanced_toggle") {
            GlassButton(text = if (showAdvanced) {
                if (isFa) "بستن گزینه‌های اختیاری" else "Hide optional settings"
            } else { if (isFa) "دسترسی‌های اختیاری و راهنما" else "Optional permissions & help" },
                icon = DynovaIcons.Sliders, onClick = { showAdvanced = !showAdvanced }, modifier = Modifier.fillMaxWidth())
        }
        if (showAdvanced) {
            item(key = "optional_overlay") {
                PermissionDetailCard(icon = DynovaIcons.Island,
                    title = if (isFa) "نمایش روی برنامه‌ها (حالت پشتیبان)" else "Display over apps (fallback)",
                    description = if (isFa) "اگر سرویس دسترس‌پذیری قطع شود، حالت پشتیبان جزیره را زیر نوار وضعیت نشان می‌دهد."
                        else "If accessibility disconnects, fallback displays the island below the status bar.",
                    granted = perm.overlayGranted, buttonLabel = if (isFa) "تنظیم مجوز" else "Manage permission",
                    onAction = onOpenOverlaySettings, isFa = isFa)
            }
            if (perm.postNotificationsRequired) item(key = "optional_notifications") {
                PermissionDetailCard(icon = DynovaIcons.Bell, title = if (isFa) "اعلان خود برنامه" else "App notifications",
                    description = if (isFa) "اختیاری؛ برای نمایش کنترل سرویس." else "Optional; for service controls.",
                    granted = perm.postNotificationsGranted, buttonLabel = if (isFa) "درخواست مجوز" else "Request permission",
                    onAction = onRequestPostNotif, isFa = isFa)
            }
            if (perm.bluetoothConnectSupported) item(key = "optional_bluetooth") {
                PermissionDetailCard(icon = DynovaIcons.Bluetooth, title = if (isFa) "نام دستگاه بلوتوث" else "Bluetooth device name",
                    description = if (isFa) "اختیاری؛ برای نمایش نام هدفون." else "Optional; shows headset name.",
                    granted = perm.bluetoothConnectGranted, buttonLabel = if (isFa) "درخواست مجوز" else "Request permission",
                    onAction = onRequestBluetooth, isFa = isFa)
            }
            item(key = "optional_help") {
                GlassCard {
                    DynovaText(if (isFa) "اگر سرویس در پس‌زمینه قطع می‌شود، تنظیمات باتری و اجرای خودکار سازنده را بررسی کنید."
                        else "If the service disconnects in the background, check battery and manufacturer autostart settings.",
                        style = DynovaTheme.typography.label, color = colors.textSecondary)
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    GlassButton(text = if (isFa) "تنظیمات باتری" else "Battery settings", icon = DynovaIcons.Battery,
                        onClick = onOpenBatterySettings, modifier = Modifier.fillMaxWidth())
                    if (perm.sdkInt >= 33) {
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        DynovaText(if (isFa) "اگر گزینه دسترس‌پذیری غیرفعال است، در اطلاعات برنامه از منوی سه‌نقطه «اجازه تنظیمات محدودشده» را بررسی کنید."
                            else "If accessibility is restricted, check Allow restricted settings in the app info menu.",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        GlassButton(text = if (isFa) "اطلاعات برنامه" else "App info", icon = DynovaIcons.ExternalLink,
                            onClick = onOpenAppDetailsSettings, modifier = Modifier.fillMaxWidth())
                    }
                    if (OverlayGeometryEngine.requiresStableOverlayWidth(perm.sdkInt, perm.manufacturer, android.os.Build.BRAND.orEmpty())) {
                        Spacer(Modifier.height(DynovaSpacing.Space8))
                        DynovaText(if (isFa) "سازگاری اندروید ۱۲: در نمای خلاصهٔ موتور W1، ناحیه لمس به اطراف کپسول محدودتر است؛ هنگام باز بودن پنل جزیره هنوز ممکن است با نوار سیستم تداخل داشته باشد."
                            else "Android 12 compatibility: W1 uses a narrower touch area when compact; the expanded island may still overlap system controls.",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                    }
                    Spacer(Modifier.height(DynovaSpacing.Space8))
                    DynovaText("${perm.manufacturer} ${perm.model} • Android SDK ${perm.sdkInt}",
                        style = DynovaTheme.typography.labelTabular, color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun PermissionDetailCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    onAction: () -> Unit,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    GlassCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
        ) {
            GlassIconBubble(icon = icon, active = granted)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
                DynovaText(title, style = DynovaTheme.typography.title, color = colors.textHeadline)
                DynovaText(
                    text = if (granted) {
                        if (isFa) "وضعیت: فعال" else "STATUS: GRANTED"
                    } else {
                        if (isFa) "وضعیت: نیازمند اقدام" else "STATUS: NOT GRANTED"
                    },
                    style = DynovaTheme.typography.caption,
                    color = if (granted) colors.textHighlight else colors.textSecondary
                )
            }
            DynovaIcon(
                imageVector = if (granted) DynovaIcons.Check else DynovaIcons.Warning,
                contentDescription = null,
                size = DynovaSpacing.IconSizeStandard,
                tint = colors.iconActive
            )
        }
        Spacer(Modifier.height(DynovaSpacing.Space12))
        DynovaText(description, style = DynovaTheme.typography.body, color = colors.textSecondary)
        Spacer(Modifier.height(DynovaSpacing.Space16))
        GlassButton(
            text = buttonLabel,
            primary = !granted,
            onClick = onAction,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ============================================================================
// 8. DIAGNOSTICS SCREEN (Live Engine Health Telemetry + Event Log)
// ============================================================================

@Composable
internal fun DiagnosticsScreen(
    deps: DynovaAppDependencies,
    bottomInset: Dp,
    onBack: () -> Unit,
    onRestartOverlay: () -> Unit
) {
    val coord = deps.coordinator
    val health by coord.diagnostics.health.collectAsState()
    val events by coord.diagnostics.events.collectAsState()
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian

    DynovaPageColumn(
        title = if (isFa) "عیب‌یابی و سلامت موتور" else "Engine Diagnostics",
        subtitle = if (isFa) "پایش زنده سرویس‌ها، رندر شیشه، حافظه و گزارش رویداد" else "Real-time service health, glass pipeline & memory telemetry",
        bottomInset = bottomInset,
        onBack = onBack
    ) {
        // Reference parity (dynova-preview.html StudioScreens::DiagnosticsScreen): a readiness hero
        // groups the same live telemetry into four clusters with a passing-checks gauge, and lists
        // the failing checks underneath, each linking to the section that fixes it.
        item(key = "engine_health") {
            // Every entry is a real field of ServiceHealthSnapshot; nothing is fabricated.
            val clusters = listOf(
                Triple(if (isFa) "پنجره" else "Overlay", DynovaIcons.Island, DynovaPreviewAccents.Music) to listOf(
                    health.superOverlayConnected || health.activeOverlayEngine != "STANDBY",
                    health.overlayWindowAttached,
                    health.statusBarHeightPx > 0,
                    health.cutoutDetected
                ),
                Triple(if (isFa) "رسانه" else "Media", DynovaIcons.MusicNote, DynovaPreviewAccents.Privacy) to listOf(
                    health.notificationListenerBound,
                    health.mediaMonitorActive,
                    health.audioHardwareActive,
                    health.batteryReceiverRegistered
                ),
                Triple(if (isFa) "موتور" else "Engine", DynovaIcons.Sparkle, DynovaPreviewAccents.Alert) to listOf(
                    health.renderEffectSupported,
                    health.agslShaderSupported,
                    health.overlayServiceRunning,
                    health.screenInteractive
                ),
                Triple(if (isFa) "سیگنال" else "Signals", DynovaIcons.Bell, DynovaPreviewAccents.Rose) to listOf(
                    !health.systemBatterySaverOn,
                    !health.isLowRamDevice
                )
            )
            val passed = clusters.sumOf { cluster -> cluster.second.count { it } }
            val total = clusters.sumOf { cluster -> cluster.second.size }
            val fraction = if (total == 0) 1f else passed.toFloat() / total
            val failing = total - passed
            GlassHeroCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12),
                    verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
                        DynovaText(if (isFa) "سلامت موتور" else "Engine health",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                        DynovaText(if (failing == 0) {
                            if (isFa) "همه‌چیز سالم" else "All systems nominal"
                        } else {
                            if (isFa) "$failing ایراد" else "$failing ${if (failing == 1) "issue" else "issues"}"
                        }, style = DynovaTheme.typography.title, color = colors.textHeadline, maxLines = 1)
                        DynovaText("$passed/$total ${if (isFa) "بررسی موفق" else "checks passing"}",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
                        // The preview states a verdict, not just a count: "نیازمند توجه" when anything
                        // fails and "سالم" when nothing does. A bare "2 ایراد" leaves the reader to
                        // decide whether that matters; the verdict is the answer.
                        DynovaText(
                            text = if (failing == 0) {
                                if (isFa) "وضعیت: سالم" else "STATUS: NOMINAL"
                            } else {
                                if (isFa) "وضعیت: نیازمند توجه" else "STATUS: NEEDS ATTENTION"
                            },
                            style = DynovaTheme.typography.caption.copy(fontSize = 9.sp, letterSpacing = 0.6.sp),
                            color = if (failing == 0) DynovaIslandSignals.Emerald else DynovaIslandSignals.Amber,
                            maxLines = 1)
                    }
                    DynovaRadialProgressRing(
                        progress = fraction,
                        color = if (failing == 0) DynovaIslandSignals.Emerald else DynovaIslandSignals.Amber,
                        size = 62.dp, strokeWidth = 4.dp
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DynovaText("${(fraction * 100).roundToInt()}", style = DynovaTheme.typography.labelTabular,
                                color = colors.textHeadline, maxLines = 1)
                            DynovaText("%", style = DynovaTheme.typography.caption,
                                color = colors.textSecondary, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(DynovaSpacing.Space12))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                    clusters.forEach { (meta, checks) ->
                        val (label, icon, accent) = meta
                        val ok = checks.count { it }
                        val complete = ok == checks.size
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                DynovaIcon(imageVector = icon, contentDescription = null,
                                    size = 12.dp, tint = if (complete) accent else DynovaIslandSignals.Coral)
                                DynovaText("$ok/${checks.size}", style = DynovaTheme.typography.captionTabular,
                                    color = if (complete) accent else DynovaIslandSignals.Coral, maxLines = 1)
                            }
                            DynovaText(label, style = DynovaTheme.typography.caption,
                                color = colors.textSecondary, maxLines = 1)
                        }
                    }
                }
            }
        }
        item(key = "health_matrix") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "وضعیت زنده زیرسیستم‌ها" else "LIVE SUBSYSTEM TELEMETRY")
                GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space12)) {
                    val rows = listOf(
                        (if (isFa) "موتور فعال پنجره" else "Active Window Engine") to health.activeOverlayEngine,
                        (if (isFa) "موتور سوپر نوار وضعیت (W1)" else "W1 Super Status-Bar Engine") to boolLabel(health.superOverlayConnected, isFa),
                        (if (isFa) "پنجره کپسول متصل" else "Capsule Window Attached") to boolLabel(health.overlayWindowAttached, isFa),
                        (if (isFa) "ارتفاع نوار وضعیت سیستم" else "System Status Bar Height") to "${health.statusBarHeightPx} px",
                        (if (isFa) "سپر اپتیکال ضد نفوذ متن" else "Opaque Capsule Core Shield") to "100% SOLID",
                        (if (isFa) "سرویس شنود اعلان" else "Notification Listener") to boolLabel(health.notificationListenerBound, isFa),
                        (if (isFa) "موتور موسیقی M1 (MediaSession)" else "M1 MediaSession Engine") to "${boolLabel(health.mediaMonitorActive, isFa)} (${health.activeMediaSessionCount})",
                        (if (isFa) "موتور موسیقی M2 (توکن اعلان)" else "M2 Notification Tokens") to "${health.notificationMediaTokenCount}",
                        (if (isFa) "موتور موسیقی M3 (خروجی صدا)" else "M3 Audio Hardware Stream") to boolLabel(health.audioHardwareActive, isFa),
                        (if (isFa) "شنود باتری و بلوتوث" else "Battery & Audio Monitor") to boolLabel(health.batteryReceiverRegistered, isFa),
                        (if (isFa) "پشتیبانی RenderEffect" else "RenderEffect Blur (API 31+)") to boolLabel(health.renderEffectSupported, isFa),
                        (if (isFa) "شیدر پیشرفته AGSL" else "AGSL RuntimeShader (API 33+)") to boolLabel(health.agslShaderSupported, isFa),
                        (if (isFa) "حافظه کش کاورها" else "Artwork LRU Cache") to "${health.artworkCacheBytes / 1024} KB (${health.artworkCacheCount})",
                        (if (isFa) "ذخیره باتری سیستم" else "System Battery Saver") to boolLabel(health.systemBatterySaverOn, isFa),
                        (if (isFa) "دستگاه کم‌حافظه (Low RAM)" else "Low-RAM Tier") to boolLabel(health.isLowRamDevice, isFa)
                    )
                    rows.forEachIndexed { idx, (k, v) ->
                        if (idx > 0) DynovaDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = DynovaSpacing.Space8),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DynovaText(k, style = DynovaTheme.typography.body, color = colors.textSecondary)
                            DynovaText(v, style = DynovaTheme.typography.labelTabular, color = colors.textHeadline)
                        }
                    }
                }
            }
        }

        // Recovery Tools
        item(key = "recovery_tools") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(title = if (isFa) "ابزارهای بازیابی" else "RECOVERY ACTIONS")
                GlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)) {
                        GlassButton(
                            text = if (isFa) "راه‌اندازی مجدد کپسول شناور" else "Restart Floating Overlay",
                            icon = DynovaIcons.Refresh,
                            onClick = onRestartOverlay,
                            modifier = Modifier.fillMaxWidth()
                        )
                        GlassButton(
                            text = if (isFa) "بازخوانی نشست‌های موسیقی و اعلان" else "Rebind Listener & Refresh Media",
                            icon = DynovaIcons.MusicNote,
                            onClick = {
                                coord.notificationEngine.requestListenerRebind()
                                coord.mediaEngine.refreshSessions()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        GlassButton(
                            text = if (isFa) "پاک‌سازی حافظه کش کاور" else "Purge Artwork Cache",
                            icon = DynovaIcons.Trash,
                            onClick = { coord.artworkCache.clear() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Live Event Log
        item(key = "event_log") {
            Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
                DynovaSectionHeader(
                    title = if (isFa) "گزارش رویدادها (${events.size})" else "DIAGNOSTIC LOG (${events.size})",
                    trailingText = if (events.isNotEmpty()) {
                        if (isFa) "پاک‌کردن" else "CLEAR"
                    } else null,
                    onTrailingClick = if (events.isNotEmpty()) {
                        { coord.diagnostics.clearEvents() }
                    } else null
                )
                if (events.isEmpty()) {
                    DynovaEmptyState(
                        icon = DynovaIcons.Diagnostics,
                        title = if (isFa) "هیچ خطا یا رویدادی ثبت نشده" else "Log Clean",
                        description = if (isFa) {
                            "تمام رویدادهای سرویس‌ها، نشست‌های موسیقی و هشدارها به‌صورت زنده در اینجا نمایش داده می‌شوند."
                        } else {
                            "Service transitions, MediaSession updates, and warnings appear here in real time."
                        }
                    )
                } else {
                    GlassCard(contentPadding = PaddingValues(horizontal = DynovaSpacing.CardPadding, vertical = DynovaSpacing.Space8)) {
                        events.take(30).forEachIndexed { idx, ev ->
                            if (idx > 0) DynovaDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = DynovaSpacing.Space8),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                            ) {
                                DynovaIcon(
                                    imageVector = when (ev.severity) {
                                        DiagnosticSeverity.INFO -> DynovaIcons.Check
                                        DiagnosticSeverity.WARNING, DiagnosticSeverity.ERROR -> DynovaIcons.Warning
                                    },
                                    contentDescription = null,
                                    size = DynovaSpacing.IconSizeSmall,
                                    tint = if (ev.severity == DiagnosticSeverity.INFO) colors.iconInactive else colors.iconActive
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    DynovaText(
                                        text = if (isFa) ev.messageFa else ev.messageEn,
                                        style = DynovaTheme.typography.label,
                                        color = colors.textHeadline
                                    )
                                    DynovaText(
                                        text = "${ev.subsystem}  •  ${TimeFormatter.formatClockTimestamp(ev.timestampMs)}",
                                        style = DynovaTheme.typography.captionTabular,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun boolLabel(value: Boolean, isFa: Boolean): String =
    if (value) (if (isFa) "ON" else "ACTIVE") else (if (isFa) "OFF" else "IDLE")

/**
 * The repeat switch, with the sentence that explains it.
 *
 * A bare "Repeat" toggle is ambiguous — repeat what, how often, and does it stop? The
 * caption underneath says the consequence in the user's own language, because the whole
 * risk of this feature is a timer that quietly never stops.
 */
@Composable
private fun RepeatToggle(
    repeatMode: TimerRepeat,
    isFa: Boolean,
    onChanged: (TimerRepeat) -> Unit
) {
    val colors = DynovaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
        DynovaSegmentedControl(
            options = listOf(
                if (isFa) "یک‌بار" else "Once",
                if (isFa) "تکرار خودکار" else "Repeat"
            ),
            selectedIndex = if (repeatMode == TimerRepeat.AUTO_RESTART) 1 else 0,
            onSelect = { index ->
                onChanged(if (index == 1) TimerRepeat.AUTO_RESTART else TimerRepeat.NONE)
            }
        )
        DynovaText(
            text = when {
                repeatMode == TimerRepeat.NONE ->
                    if (isFa) "تایمر پس از پایان متوقف می‌شود."
                    else "The timer stops when it finishes."
                else ->
                    if (isFa) "همان مدت دوباره از نو شروع می‌شود، حداکثر ${TimerRepeatPolicy.MAX_AUTO_RESTARTS} بار."
                    else "The same duration starts again, up to ${TimerRepeatPolicy.MAX_AUTO_RESTARTS} times."
            },
            style = DynovaTheme.typography.caption,
            color = colors.textSecondary
        )
    }
}
