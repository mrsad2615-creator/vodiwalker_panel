package com.dynova.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaPreviewAccents
import com.dynova.designsystem.GlassHeroCard
import com.dynova.designsystem.GlassIconBubble
import com.dynova.designsystem.DynovaModalSheet
import com.dynova.designsystem.DynovaSectionHeader
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTextField
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassCard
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
            GlassHeroCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    GlassIconBubble(icon = DynovaIcons.Layers, size = 38.dp, accent = DynovaPreviewAccents.Rose)
                    Column(Modifier.weight(1f)) {
                        DynovaText(if (fa) "نمایه‌های ذخیره‌شده" else "Saved profiles",
                            style = DynovaTheme.typography.caption, color = colors.textSecondary)
                        DynovaText("${profiles.size} " + if (fa) "نمایه" else if (profiles.size == 1) "profile" else "profiles",
                            style = DynovaTheme.typography.titleLarge, color = colors.textHeadline)
                    }
                    DynovaText(settings.themeMode.name.replace('_', ' '), style = DynovaTheme.typography.caption,
                        color = colors.textSecondary, maxLines = 1, modifier = Modifier.weight(.6f, fill = false))
                }
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "از تنظیمات فعلی ظاهر، موقعیت، جلوه‌ها، ژست‌ها و حالت جزیره یک نمایه بسازید. این نمایه بکاپ کامل نیست؛ تاریخچه، مجوزها و فیلتر برنامه‌ها را شامل نمی‌شود. زمان فعال حالت فیلم تغییر نمی‌کند."
                    else "Save current appearance, position, effects, gestures and island mode. Profiles are not full backups: history, permissions and app filters are not included. Active movie deadlines are preserved.",
                    style = DynovaTheme.typography.body, color = colors.textSecondary)
                Spacer(Modifier.height(12.dp))
                DynovaTextField(value = name, onValueChange = { name = it.take(60) }, placeholder = if (fa) "نام نمایه" else "Profile name")
                Spacer(Modifier.height(10.dp))
                GlassButton(text = if (fa) "ذخیرهٔ تنظیمات فعلی" else "Save current settings", icon = DynovaIcons.Layers,
                    modifier = Modifier.fillMaxWidth(), primary = true,
                    enabled = name.isNotBlank() && profiles.size < 12 && status == ProfileStorageStatus.READY,
                    onClick = { val requested = name; runOp(if (fa) "نمایه ذخیره شد" else "Profile saved") { repo.saveCurrentProfile(requested).also { if (it) name = "" } } })
                feedback?.let { Spacer(Modifier.height(8.dp)); DynovaText(it, style = DynovaTheme.typography.label, color = colors.textSecondary) }
            }
        }
        item(key = "profile_list") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DynovaSectionHeader(title = if (fa) "نمایه‌ها (${profiles.size}/۱۲)" else "PROFILES (${profiles.size}/12)")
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
                    else -> profiles.forEach { profile ->
                        GlassCard {
                            DynovaText(profile.name, style = DynovaTheme.typography.title, color = colors.textHeadline)
                            Spacer(Modifier.height(8.dp))
                            GlassButton(text = if (fa) "اعمال نمایه" else "Apply profile", modifier = Modifier.fillMaxWidth(), onClick = { applying = profile })
                            Spacer(Modifier.height(6.dp))
                            GlassButton(text = if (fa) "حذف" else "Delete", modifier = Modifier.fillMaxWidth(), onClick = { deleting = profile })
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
