package com.sukoon.dhikr.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sukoon.dhikr.core.BeadStyle
import com.sukoon.dhikr.core.HapticLevel
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.LocalSukoonSurfaces
import com.sukoon.dhikr.core.MotionLevel
import com.sukoon.dhikr.core.Radius
import com.sukoon.dhikr.core.SoundStyle
import com.sukoon.dhikr.core.Spacing
import com.sukoon.dhikr.core.SukoonType
import com.sukoon.dhikr.domain.logic.BackupCodec
import com.sukoon.dhikr.domain.logic.ReminderPlanner
import com.sukoon.dhikr.domain.model.Reminder
import com.sukoon.dhikr.render.Atmosphere
import com.sukoon.dhikr.ui.AppViewModel
import com.sukoon.dhikr.ui.components.Chip
import com.sukoon.dhikr.ui.components.ConfirmDialog
import com.sukoon.dhikr.ui.components.GhostButton
import com.sukoon.dhikr.ui.components.Hairline
import com.sukoon.dhikr.ui.components.PrimaryButton
import com.sukoon.dhikr.ui.components.SectionHeader
import com.sukoon.dhikr.ui.components.SukoonCard
import com.sukoon.dhikr.ui.components.Toggle

/**
 * Settings & data management. Fully local; destructive actions confirm first.
 */
@Composable
fun SettingsScreen(appViewModel: AppViewModel) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    val context = LocalContext.current
    val settings by appViewModel.settings.collectAsState()
    val reminders by appViewModel.reminders.collectAsState()
    val backupResult by appViewModel.lastBackupResult.collectAsState()

    var reminderEditor by remember { mutableStateOf<Reminder?>(null) }
    var reminderEditorOpen by remember { mutableStateOf(false) }
    var deleteReminder by remember { mutableStateOf<Reminder?>(null) }
    var showClearAll by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var importMode by remember { mutableStateOf<BackupCodec.ImportMode?>(null) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { appViewModel.rescheduleReminders() }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { appViewModel.exportData(it) } }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            // Ask merge/replace first via dialog; stash uri.
            importMode = BackupCodec.ImportMode.MERGE
            appViewModel.importData(it, importMode ?: BackupCodec.ImportMode.MERGE)
        }
    }

    val snack = when (backupResult) {
        "export_ok" -> strings.exportDone
        "import_ok" -> strings.importDone
        "import_fail" -> strings.importFailed
        "clear_ok" -> strings.clearAllDone
        else -> null
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            with(Atmosphere) {
                drawSky()
                drawStars(count = 30)
                drawVignette()
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.lg),
        ) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                strings.settingsTitle,
                color = surfaces.accentBright,
                fontFamily = SukoonType.Display,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
            )

            snack?.let {
                Spacer(Modifier.height(Spacing.sm))
                SukoonCard(Modifier.fillMaxWidth()) {
                    Text(it, color = surfaces.success, fontFamily = SukoonType.Body, fontSize = 13.sp)
                }
                LaunchedEffect(backupResult) {
                    kotlinx.coroutines.delay(2600)
                    appViewModel.consumeBackupResult()
                }
            }

            // ————— Appearance —————
            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.sectionAppearance)

            SukoonCard(Modifier.fillMaxWidth()) {
                SettingRow(strings.language) {
                    Chip(strings.languageFa, selected = settings.language == "fa") { appViewModel.setLanguage("fa") }
                    Spacer(Modifier.width(Spacing.sm))
                    Chip(strings.languageEn, selected = settings.language == "en") { appViewModel.setLanguage("en") }
                }
                Hairline()
                SettingRow(strings.beadStyle) {
                    Chip(strings.beadPearl, selected = settings.beadStyle == BeadStyle.PEARL) { appViewModel.setBeadStyle(BeadStyle.PEARL) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.beadAmber, selected = settings.beadStyle == BeadStyle.AMBER) { appViewModel.setBeadStyle(BeadStyle.AMBER) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.beadTeal, selected = settings.beadStyle == BeadStyle.TEAL) { appViewModel.setBeadStyle(BeadStyle.TEAL) }
                }
                Hairline()
                SettingRow(strings.motionLevel) {
                    Chip(strings.motionFull, selected = settings.motionLevel == MotionLevel.FULL) { appViewModel.setMotionLevel(MotionLevel.FULL) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.motionSubtle, selected = settings.motionLevel == MotionLevel.SUBTLE) { appViewModel.setMotionLevel(MotionLevel.SUBTLE) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.motionReduced, selected = settings.motionLevel == MotionLevel.REDUCED) { appViewModel.setMotionLevel(MotionLevel.REDUCED) }
                }
            }

            // ————— Feedback —————
            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.sectionFeedback)
            SukoonCard(Modifier.fillMaxWidth()) {
                SettingRow(strings.haptics) {
                    Chip(strings.hapticsOff, selected = settings.hapticLevel == HapticLevel.OFF) { appViewModel.setHapticLevel(HapticLevel.OFF) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.hapticsLight, selected = settings.hapticLevel == HapticLevel.LIGHT) { appViewModel.setHapticLevel(HapticLevel.LIGHT) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.hapticsMedium, selected = settings.hapticLevel == HapticLevel.MEDIUM) { appViewModel.setHapticLevel(HapticLevel.MEDIUM) }
                }
                Hairline()
                SettingRow(strings.sound) {
                    Chip(strings.soundOff, selected = settings.soundStyle == SoundStyle.OFF) { appViewModel.setSoundStyle(SoundStyle.OFF) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.soundSoft, selected = settings.soundStyle == SoundStyle.SOFT) { appViewModel.setSoundStyle(SoundStyle.SOFT) }
                    Spacer(Modifier.width(Spacing.xs))
                    Chip(strings.soundWood, selected = settings.soundStyle == SoundStyle.WOOD) { appViewModel.setSoundStyle(SoundStyle.WOOD) }
                }
            }

            // ————— Counter —————
            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.sectionCounter)
            SukoonCard(Modifier.fillMaxWidth()) {
                SettingRow(strings.volumeKeysCount) {
                    Toggle(settings.countWithVolume) { appViewModel.setCountWithVolume(it) }
                }
                Text(
                    strings.volumeKeysCountHint,
                    color = surfaces.textFaint,
                    fontFamily = SukoonType.Body,
                    fontSize = 11.sp,
                )
            }

            // ————— Reminders —————
            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.sectionReminders) {
                Chip(strings.addReminder, selected = false) {
                    reminderEditor = null
                    reminderEditorOpen = true
                }
            }
            SukoonCard(Modifier.fillMaxWidth()) {
                Text(
                    strings.remindersHint,
                    color = surfaces.textFaint,
                    fontFamily = SukoonType.Body,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(Spacing.md))

                val hasNotifPermission =
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED

                if (!hasNotifPermission) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            strings.reminderPermissionNeeded,
                            color = surfaces.danger,
                            fontFamily = SukoonType.Body,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                        GhostButton(strings.reminderGrant) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.md))
                }

                reminders.forEach { r ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).clickable {
                            reminderEditor = r
                            reminderEditorOpen = true
                        }) {
                            Text(
                                r.label.ifBlank { strings.reminders },
                                color = surfaces.accentBright,
                                fontFamily = SukoonType.Body,
                                fontSize = 14.sp,
                            )
                            Text(
                                "%02d:%02d · %s".format(
                                    r.hour, r.minute,
                                    if (r.daysMask == ReminderPlanner.ALL_DAYS) strings.everyDay
                                    else dayMaskLabel(r.daysMask, strings),
                                ),
                                color = surfaces.textFaint,
                                fontFamily = SukoonType.Body,
                                fontSize = 11.sp,
                            )
                        }
                        Toggle(r.isEnabled) { appViewModel.toggleReminder(r) }
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            strings.delete,
                            color = surfaces.danger,
                            fontFamily = SukoonType.Body,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { deleteReminder = r },
                        )
                    }
                }

                Spacer(Modifier.height(Spacing.md))
                Text(strings.quietHoursHint, color = surfaces.textFaint, fontFamily = SukoonType.Body, fontSize = 11.sp)
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    "%02d:%02d – %02d:%02d".format(
                        settings.quietFromMinutes / 60, settings.quietFromMinutes % 60,
                        settings.quietToMinutes / 60, settings.quietToMinutes % 60,
                    ),
                    color = surfaces.textMuted,
                    fontFamily = SukoonType.Body,
                    fontSize = 13.sp,
                )
            }

            // ————— Data —————
            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.sectionData)
            SukoonCard(Modifier.fillMaxWidth()) {
                DataAction(strings.exportData) {
                    exportLauncher.launch("sukoon-backup-${System.currentTimeMillis()}.json")
                }
                Hairline()
                DataAction(strings.importData) {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
                Hairline()
                DataAction(strings.clearAllData, danger = true) { showClearAll = true }
            }

            // ————— About —————
            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.sectionAbout)
            SukoonCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        strings.appName,
                        color = surfaces.accentBright,
                        fontFamily = SukoonType.Wordmark,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 2.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(surfaces.accent.copy(alpha = 0.15f))
                            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                    ) {
                        Text(strings.offlineBadge, color = surfaces.accentBright, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    "${strings.versionLabel} 1.0.0",
                    color = surfaces.textFaint,
                    fontFamily = SukoonType.Body,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(Spacing.sm))
                GhostButton(strings.privacyTitle) { showPrivacy = true }
            }

            Spacer(Modifier.height(Spacing.xxl))
        }
    }

    if (reminderEditorOpen) {
        ReminderEditorDialog(
            existing = reminderEditor,
            onClose = { reminderEditorOpen = false },
            onSave = { label, hour, minute, mask ->
                appViewModel.saveReminder(reminderEditor?.id, label, hour, minute, mask)
                reminderEditorOpen = false
            },
        )
    }

    deleteReminder?.let { r ->
        ConfirmDialog(
            title = strings.reminderDeleteTitle,
            body = strings.reminderDeleteBody,
            confirmText = strings.delete,
            cancelText = strings.cancel,
            onConfirm = { appViewModel.deleteReminder(r.id) },
            onDismiss = { deleteReminder = null },
        )
    }

    if (showClearAll) {
        ConfirmDialog(
            title = strings.clearAllTitle,
            body = strings.clearAllBody,
            confirmText = strings.clearAllData,
            cancelText = strings.cancel,
            onConfirm = { appViewModel.clearAllData {} },
            onDismiss = { showClearAll = false },
        )
    }

    if (showPrivacy) {
        Dialog(onDismissRequest = { showPrivacy = false }) {
            SukoonCard {
                Column {
                    Text(
                        strings.privacyTitle,
                        color = surfaces.accentBright,
                        fontFamily = SukoonType.Body,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                    Spacer(Modifier.height(Spacing.md))
                    Text(
                        strings.privacyBody,
                        color = surfaces.textMuted,
                        fontFamily = SukoonType.Body,
                        fontSize = 13.5.sp,
                        lineHeight = 22.sp,
                    )
                    Spacer(Modifier.height(Spacing.xl))
                    PrimaryButton(strings.close, onClick = { showPrivacy = false })
                }
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, trailing: @Composable () -> Unit) {
    val surfaces = LocalSukoonSurfaces.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = surfaces.textMuted,
            fontFamily = SukoonType.Body,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

@Composable
private fun DataAction(label: String, danger: Boolean = false, onClick: () -> Unit) {
    val surfaces = LocalSukoonSurfaces.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.md),
    ) {
        Text(
            label,
            color = if (danger) surfaces.danger else surfaces.accentBright,
            fontFamily = SukoonType.Body,
            fontSize = 14.sp,
        )
    }
}

private fun dayMaskLabel(mask: Int, strings: com.sukoon.dhikr.core.SukoonStrings): String {
    val names = listOf(strings.daySun, strings.dayMon, strings.dayTue, strings.dayWed, strings.dayThu, strings.dayFri, strings.daySat)
    return names.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(" ")
}

@Composable
private fun ReminderEditorDialog(
    existing: Reminder?,
    onClose: () -> Unit,
    onSave: (label: String, hour: Int, minute: Int, mask: Int) -> Unit,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current

    var label by remember { mutableStateOf(existing?.label ?: "") }
    var hour by remember { mutableStateOf((existing?.hour ?: 6).toString()) }
    var minute by remember { mutableStateOf((existing?.minute ?: 0).toString()) }
    var mask by remember { mutableStateOf(existing?.daysMask ?: ReminderPlanner.ALL_DAYS) }

    Dialog(onDismissRequest = onClose) {
        SukoonCard {
            Column {
                Text(
                    if (existing == null) strings.addReminder else strings.editReminder,
                    color = surfaces.accentBright,
                    fontFamily = SukoonType.Body,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
                Spacer(Modifier.height(Spacing.lg))

                Text(strings.reminderLabelField, color = surfaces.textFaint, fontSize = 11.sp)
                Spacer(Modifier.height(Spacing.xs))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radius.sm))
                        .background(surfaces.raised)
                        .padding(Spacing.md),
                ) {
                    BasicTextField(
                        value = label,
                        onValueChange = { label = it },
                        singleLine = true,
                        textStyle = TextStyle(color = surfaces.accentBright, fontFamily = SukoonType.Body, fontSize = 14.sp),
                        cursorBrush = SolidColor(surfaces.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(Modifier.height(Spacing.md))
                Text(strings.reminderTimeField, color = surfaces.textFaint, fontSize = 11.sp)
                Spacer(Modifier.height(Spacing.xs))
                Row {
                    Box(
                        Modifier
                            .width(80.dp)
                            .clip(RoundedCornerShape(Radius.sm))
                            .background(surfaces.raised)
                            .padding(Spacing.md),
                    ) {
                        BasicTextField(
                            value = hour,
                            onValueChange = { v -> if (v.length <= 2 && v.all { it.isDigit() }) hour = v },
                            singleLine = true,
                            textStyle = TextStyle(color = surfaces.accentBright, fontFamily = SukoonType.Body, fontSize = 16.sp),
                            cursorBrush = SolidColor(surfaces.accent),
                        )
                    }
                    Text(" : ", color = surfaces.textMuted, fontSize = 18.sp)
                    Box(
                        Modifier
                            .width(80.dp)
                            .clip(RoundedCornerShape(Radius.sm))
                            .background(surfaces.raised)
                            .padding(Spacing.md),
                    ) {
                        BasicTextField(
                            value = minute,
                            onValueChange = { v -> if (v.length <= 2 && v.all { it.isDigit() }) minute = v },
                            singleLine = true,
                            textStyle = TextStyle(color = surfaces.accentBright, fontFamily = SukoonType.Body, fontSize = 16.sp),
                            cursorBrush = SolidColor(surfaces.accent),
                        )
                    }
                }

                Spacer(Modifier.height(Spacing.md))
                Text(strings.reminderDays, color = surfaces.textFaint, fontSize = 11.sp)
                Spacer(Modifier.height(Spacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    val dayNames = listOf(strings.daySun, strings.dayMon, strings.dayTue, strings.dayWed, strings.dayThu, strings.dayFri, strings.daySat)
                    dayNames.forEachIndexed { i, n ->
                        val selected = mask and (1 shl i) != 0
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(Radius.sm))
                                .background(if (selected) surfaces.accent.copy(alpha = 0.22f) else surfaces.raised)
                                .clickable { mask = mask xor (1 shl i) }
                                .padding(vertical = Spacing.sm),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                n,
                                color = if (selected) surfaces.accentBright else surfaces.textFaint,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(Spacing.xl))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    GhostButton(strings.cancel, onClick = onClose)
                    PrimaryButton(strings.save, onClick = {
                        val h = hour.toIntOrNull()?.coerceIn(0, 23) ?: 6
                        val m = minute.toIntOrNull()?.coerceIn(0, 59) ?: 0
                        onSave(label, h, m, mask)
                    })
                }
            }
        }
    }
}
