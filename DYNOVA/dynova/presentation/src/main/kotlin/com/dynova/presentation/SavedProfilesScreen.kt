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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynova.designsystem.DynovaColorSchemes
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaEllipticalBrush
import com.dynova.designsystem.DynovaHeroPanel
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIconWell
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaModalSheet
import com.dynova.designsystem.DynovaPreviewAccents
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaTag
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTextField
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassCard
import com.dynova.designsystem.GlassIconBubble
import com.dynova.designsystem.dynovaPressable
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.repository.ProfileStorageStatus
import com.dynova.domain.repository.SavedIslandProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SavedProfilesScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val repo = deps.coordinator.settingsRepository
    val profiles by repo.savedProfiles.collectAsState()
    val settings by repo.settings.collectAsState()
    val status by repo.profileStorageStatus.collectAsState()
    val scope = rememberCoroutineScope()
    val fa = DynovaTheme.isPersian
    val colors = DynovaTheme.colors
    var name by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<SavedIslandProfile?>(null) }
    var applying by remember { mutableStateOf<SavedIslandProfile?>(null) }
    fun runOp(successText: String, block: suspend () -> Boolean) {
        scope.launch {
            try {
                feedback = if (block()) successText else if (fa) "عملیات انجام نشد. نام و تعداد نمایه‌ها را بررسی کنید." else "Could not complete the action. Check the name and profile limit."
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                feedback = if (fa) "ذخیره‌سازی در دسترس نیست؛ داده‌های قبلی حذف نشدند." else "Storage is unavailable; existing data was not deleted."
            }
        }
    }
    DynovaPageColumn(title = if (fa) "نمایه‌های جزیره" else "Island profiles",
        subtitle = if (fa) "سبک‌های شخصی، آماده برای استفاده" else "Your saved island styles", bottomInset = bottomInset, onBack = onBack) {
        item(key = "profile_description") {
            DynovaHeroPanel(rim = if (profiles.isEmpty()) DynovaPreviewAccents.Privacy else DynovaPreviewAccents.Rose) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    DynovaIconWell(DynovaIcons.Layers, DynovaPreviewAccents.Rose)
                    Column(Modifier.weight(1f)) {
                        DynovaText(if (fa) "نمایه‌های ذخیره‌شده" else "Saved profiles",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        DynovaText("${profiles.size} " + if (fa) "نمایه" else if (profiles.size == 1) "profile" else "profiles",
                            style = DynovaTheme.typography.titleLarge, color = colors.textHeadline)
                    }
                    DynovaTag(settings.themeMode.name.substringBefore('_'), DynovaPreviewAccents.Rose)
                }
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "از تنظیمات فعلی ظاهر، موقعیت، جلوه‌ها، ژست‌ها و حالت جزیره یک نمایه بسازید. این نمایه بکاپ کامل نیست؛ تاریخچه، مجوزها و فیلتر برنامه‌ها را شامل نمی‌شود. زمان فعال حالت فیلم تغییر نمی‌کند."
                    else "Save current appearance, position, effects, gestures and island mode. Profiles are not full backups: history, permissions and app filters are not included. Active movie deadlines are preserved.",
                    style = DynovaTheme.typography.caption, color = colors.textSecondary)
                Spacer(Modifier.height(12.dp))
                DynovaTextField(value = name, onValueChange = { name = it.take(60) }, placeholder = if (fa) "نام نمایه" else "Profile name")
                Spacer(Modifier.height(10.dp))
                GlassButton(text = if (fa) "ذخیرهٔ تنظیمات فعلی" else "Save current settings", icon = DynovaIcons.Plus,
                    modifier = Modifier.fillMaxWidth(), primary = true,
                    enabled = name.isNotBlank() && profiles.size < 12 && status == ProfileStorageStatus.READY,
                    onClick = { val requested = name; runOp(if (fa) "نمایه ذخیره شد" else "Profile saved") { repo.saveCurrentProfile(requested).also { if (it) name = "" } } })
                feedback?.let { Spacer(Modifier.height(8.dp)); DynovaText(it, style = DynovaTheme.typography.label, color = colors.textSecondary) }
            }
        }
        item(key = "profile_list") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "نمایه‌ها (${profiles.size}/۱۲)" else "PROFILES (${profiles.size}/12)", accent = DynovaPreviewAccents.Rose)
                when {
                    status == ProfileStorageStatus.LOADING -> DynovaText(if (fa) "در حال بارگذاری…" else "Loading…", style = DynovaTheme.typography.body, color = colors.textSecondary)
                    status == ProfileStorageStatus.ERROR -> DynovaText(if (fa) "خواندن نمایه‌ها ناموفق بود؛ دادهٔ موجود حفظ شده است." else "Profiles could not be read; existing data has been retained.", style = DynovaTheme.typography.body, color = colors.textSecondary)
                    profiles.isEmpty() -> GlassCard {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassIconBubble(icon = DynovaIcons.Plus, size = 44.dp, accent = DynovaPreviewAccents.Rose)
                            DynovaText(if (fa) "هنوز نمایه‌ای ذخیره نشده است." else "No saved profiles yet.",
                                style = DynovaTheme.typography.body, color = colors.textSecondary)
                        }
                    }
                    else -> GlassCard {
                        profiles.forEachIndexed { index, profile ->
                            if (index > 0) DynovaDivider()
                            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                val mode = remember(profile.presetJson) { profile.themeMode() }
                                ProfileThemeSwatch(mode)
                                Column(Modifier.weight(1f).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    DynovaText(profile.name, style = DynovaTheme.typography.body, color = colors.textHeadline, maxLines = 2)
                                    DynovaText(mode.name.replace('_', ' '), style = DynovaTheme.typography.caption.copy(fontSize = 10.sp),
                                        color = colors.textSecondary, maxLines = 1)
                                }
                                ProfileAction(DynovaIcons.Check, DynovaPreviewAccents.Rose,
                                    if (fa) "اعمال نمایه: ${profile.name}" else "Apply profile: ${profile.name}") { applying = profile }
                                ProfileAction(DynovaIcons.Trash, DynovaPreviewAccents.Danger,
                                    if (fa) "حذف نمایه: ${profile.name}" else "Delete profile: ${profile.name}") { deleting = profile }
                            }
                        }
                    }
                }
            }
        }
    }
    DynovaModalSheet(visible = applying != null, title = if (fa) "اعمال نمایه؟" else "Apply profile?", onDismiss = { applying = null }) {
        DynovaText(if (fa) "تنظیمات ذخیره‌شدهٔ «${applying?.name.orEmpty()}» جای تنظیمات فعلی آن بخش‌ها را می‌گیرند." else "Saved settings in ${applying?.name.orEmpty()} will replace the corresponding current settings.", style = DynovaTheme.typography.body, color = colors.textSecondary)
        GlassButton(text = if (fa) "انصراف" else "Cancel", onClick = { applying = null })
        GlassButton(text = if (fa) "اعمال" else "Apply", onClick = { val id = applying?.id; applying = null; if (id != null) runOp(if (fa) "نمایه اعمال شد" else "Profile applied") { repo.applySavedProfile(id) } })
    }
    DynovaModalSheet(visible = deleting != null, title = if (fa) "حذف نمایه؟" else "Delete profile?", onDismiss = { deleting = null }) {
        DynovaText(if (fa) "فقط نمایهٔ ذخیره‌شده حذف می‌شود؛ تنظیمات فعلی تغییر نمی‌کنند." else "Only the saved profile is deleted; current settings stay unchanged.", style = DynovaTheme.typography.body, color = colors.textSecondary)
        GlassButton(text = if (fa) "انصراف" else "Cancel", onClick = { deleting = null })
        GlassButton(text = if (fa) "حذف نمایه" else "Delete profile", onClick = { val id = deleting?.id; deleting = null; if (id != null) runOp(if (fa) "نمایه حذف شد" else "Profile deleted") { repo.deleteSavedProfile(id) } })
    }
}

/** Theme stored in the preset. Presets older than the field fall back to the default theme. */
private fun SavedIslandProfile.themeMode(): DynovaThemeMode {
    val name = runCatching { org.json.JSONObject(presetJson).optString("themeMode") }.getOrNull()
    return DynovaThemeMode.entries.firstOrNull { it.name == name } ?: DynovaThemeMode.NOIR_GLASS
}

@Composable
private fun ProfileThemeSwatch(mode: DynovaThemeMode) {
    val scheme = remember(mode) { DynovaColorSchemes.forMode(mode) }
    val shape = RoundedCornerShape(14.dp)
    val glow = remember(mode) {
        DynovaEllipticalBrush(0.22f, 0.18f, 0.7f, 0.7f, 0f to DynovaPreviewAccents.Music.copy(alpha = 0.34f), 0.62f to DynovaPreviewAccents.Music.copy(alpha = 0f))
    }
    Box(Modifier.size(44.dp).clip(shape).background(Brush.verticalGradient(listOf(scheme.surfaceElevated, scheme.background)))
        .background(glow).border(1.dp, scheme.borderStrong.copy(alpha = 0.16f), shape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(20.dp, 8.dp).background(scheme.capsuleBase, CircleShape)
            .border(1.dp, scheme.borderStrong.copy(alpha = 0.32f), CircleShape))
    }
}

/** 30dp key inside a full-size touch target. */
@Composable
private fun ProfileAction(icon: ImageVector, accent: Color, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).semantics { contentDescription = label }.dynovaPressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            DynovaIcon(icon, contentDescription = null, size = 15.dp, tint = if (DynovaTheme.colors.isLight) DynovaTheme.colors.textHeadline else accent)
        }
    }
}
