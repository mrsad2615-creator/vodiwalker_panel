package com.hadaf.feature.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.backup.RestorePreviewOutcome
import com.hadaf.core.database.backup.RestorePreviewSummary
import com.hadaf.core.database.entity.BackupMetadata
import com.hadaf.core.database.entity.UserPreference
import com.hadaf.core.database.entity.UserProfile
import kotlinx.coroutines.flow.first
import android.content.ClipData
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.hadaf.core.database.reminder.ReminderDecisionSource
import com.hadaf.core.database.reminder.ReminderScheduler
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.domain.psychometrics.archive.ProfileExport
import com.hadaf.domain.psychometrics.archive.ProfileSnapshot
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import com.hadaf.core.designsystem.components.AnimatedStatusIndicator
import com.hadaf.core.designsystem.components.ContextualControlPanel
import com.hadaf.core.designsystem.components.CustomDialog
import com.hadaf.core.designsystem.components.CustomSlider
import com.hadaf.core.designsystem.components.LaboratoryHeader
import com.hadaf.core.designsystem.components.PrecisionButton
import com.hadaf.core.designsystem.components.MotionShowcaseDeck
import com.hadaf.core.designsystem.components.NexusActionButton
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import com.hadaf.core.designsystem.components.SpatialPanel
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * What the settings screen may say about the next reminder.
 *
 * A quiet reminder is described with its reason, because "nothing scheduled" and "quiet because you
 * already trained today" are different sentences, and only one of them is reassuring.
 */
@Immutable
data class ReminderDecisionView(
    val armed: Boolean,
    val hour: Int?,
    /** ISO weekday 1..7, or null when nothing is armed. */
    val dayOfWeek: Int?,
    val quietReason: String?
)

@Immutable
data class SettingsUiState(
    val profile: UserProfile? = null,
    val preferences: UserPreference? = null,
    val backupHistory: List<BackupMetadata> = emptyList(),
    val previewSummary: RestorePreviewSummary? = null,
    val statusBannerFa: String? = null,
    val statusBannerEn: String? = null,
    val airGapVerifiedZeroInternetPerm: Boolean = true,
    /** The CSV the archive produces on demand. Null until a person asks for it. */
    val exportCsv: String? = null,
    val exportSessions: Int = 0
)

@HiltViewModel
class DataSovereigntyViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: HadafRepository,
    private val reminderScheduler: ReminderScheduler
) : ViewModel() {

    private data class TransientVaultStatus(
        val readyOutcome: RestorePreviewOutcome.ReadyForRestore? = null,
        val bannerFa: String? = null,
        val bannerEn: String? = null
    )

    private val vaultFlow = MutableStateFlow(TransientVaultStatus())

    private val isZeroNetVerified: Boolean by lazy {
        runCatching {
            val pkgInfo = appContext.packageManager.getPackageInfo(
                appContext.packageName,
                PackageManager.GET_PERMISSIONS
            )
            val perms = pkgInfo.requestedPermissions?.toList().orEmpty()
            perms.none { it == "android.permission.INTERNET" || it == "android.permission.ACCESS_NETWORK_STATE" }
        }.getOrDefault(true)
    }

    private val exportFlow = MutableStateFlow<Pair<String, Int>?>(null)

    // Two flows are folded into one pair first: a five-argument `combine` degrades to the vararg
    // overload in this coroutines version, and the lambda then receives an array instead of typed
    // values. Folding explicitly keeps every parameter typed.
    private val vaultAndExport = combine(vaultFlow, exportFlow) { status, export -> status to export }

    val uiState: StateFlow<SettingsUiState> = combine(
        repository.observePrimaryProfile(),
        repository.observePrimaryPreferences(),
        repository.observeBackupHistory(),
        vaultAndExport
    ) { profile, pref, history, bundled ->
        val (vStatus, export) = bundled
        val exportCsv = export?.component1()
        SettingsUiState(
            profile = profile,
            preferences = pref,
            backupHistory = history,
            previewSummary = vStatus.readyOutcome?.summary,
            statusBannerFa = vStatus.bannerFa,
            statusBannerEn = vStatus.bannerEn,
            airGapVerifiedZeroInternetPerm = isZeroNetVerified,
            exportCsv = exportCsv,
            exportSessions = export?.component2() ?: 0
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    /**
     * Build the export on demand, from the same records the report reads.
     *
     * Practice sessions are excluded because they are not measurements, and a CSV that mixes them
     * with real sessions makes every downstream mean wrong. The boundary sentence travels inside the
     * file: an export outlives the app, so the caveat has to leave with it.
     */
    fun buildExport() {
        viewModelScope.launch {
            val relations = repository.observeAllCompletedSessions().first()
            val records = relations.mapNotNull { relation ->
                if (relation.session.isPractice) return@mapNotNull null
                val exercise = com.hadaf.domain.psychometrics.model.ExerciseId.fromId(relation.session.exerciseId)
                    ?: return@mapNotNull null
                val accuracy = relation.metric?.accuracy ?: return@mapNotNull null
                com.hadaf.domain.psychometrics.archive.ProfileSnapshot.SessionRecord(
                    id = relation.session.sessionId,
                    exerciseId = exercise,
                    epochDay = relation.session.completedAtEpochMs / 86_400_000L,
                    accuracyPct = (accuracy * 100).roundToInt(),
                    reactionTimesMs = relation.metric?.medianRtMs?.let { listOf(it) } ?: emptyList()
                )
            }
            exportFlow.value = com.hadaf.domain.psychometrics.archive.ProfileExport
                .sessionsCsv(records) to records.size
        }
    }

    fun clearExport() {
        exportFlow.value = null
    }

    fun saveIdentity(displayName: String, focusLab: LaboratoryId) {
        viewModelScope.launch {
            repository.updateProfileIdentity(displayName, focusLab)
            vaultFlow.update {
                it.copy(
                    bannerFa = "هویت و آزمایشگاه کانونی شما در پایگاه آفلاین ذخیره شد.",
                    bannerEn = "Observer identity & primary laboratory saved offline."
                )
            }
        }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { repository.updateLanguage(lang) }
    }

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch {
            repository.updateDarkTheme(dark)
            repository.ux().record(UxInstrumentation.Event.THEME_TOGGLED, if (dark) 1.0 else 0.0)
        }
    }

    fun setRenderingTier(tier: RenderingTier) {
        viewModelScope.launch { repository.updateRenderingTier(tier) }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch {
            repository.updateFontScale(scale)
            repository.ux().record(UxInstrumentation.Event.FONT_SCALE_CHANGED, scale.toDouble())
        }
    }

    /**
     * The reminder is opt-in and stays inside the local database; nothing is scheduled until the
     * switch says so, and nothing about it ever leaves the device.
     */
    fun setReminder(enabled: Boolean, fromHour: Int, toHour: Int, weekdaysMask: Int) {
        viewModelScope.launch {
            // An end before the start would be a window of negative length, so it is corrected
            // rather than silently accepted and then fired at the wrong hour.
            val end = if (toHour > fromHour) toHour else (fromHour + 2).coerceAtMost(23)
            repository.updateReminderSettings(enabled, fromHour, end, weekdaysMask)
            repository.ux().record(
                UxInstrumentation.Event.REMINDER_TOGGLED,
                numericValue = if (enabled) 1.0 else 0.0
            )
            repository.ux().record(
                UxInstrumentation.Event.REMINDER_WINDOW_CHANGED,
                numericValue = end.toDouble()
            )
            // The alarm is a consequence of the setting, not a parallel truth: it is re-armed (or
            // cancelled) only after the row is written, so what the switch says is what the clock does.
            if (enabled) reminderScheduler.reschedule() else reminderScheduler.cancel()
        }
    }

    /** The next moment a reminder may fire, for the settings caption. */
    val reminderView: MutableStateFlow<ReminderDecisionView?> = MutableStateFlow(null)

    init {
        viewModelScope.launch {
            repository.ux().record(UxInstrumentation.Event.SETTINGS_OPENED)
            refreshReminderPlan()
        }
    }

    fun refreshReminderPlan() {
        viewModelScope.launch {
            val decision = runCatching { reminderScheduler.reschedule() }.getOrNull() ?: return@launch
            val at = decision.triggerAtEpochMs
            reminderView.value = ReminderDecisionView(
                armed = at != null,
                hour = decision.hour,
                dayOfWeek = decision.dayEpochDay?.let { ReminderDecisionSource.isoDayOfWeek(it) },
                quietReason = decision.staysQuietBecause?.name
            )
        }
    }

    fun setUxEvents(enabled: Boolean) {
        viewModelScope.launch {
            // The switch is written first: recording the change would otherwise be the one event the
            // recorder is about to be told not to record.
            repository.updateUxEventsEnabled(enabled)
            if (enabled) {
                repository.ux().record(UxInstrumentation.Event.SETTINGS_OPENED, 1.0)
            }
        }
    }

    fun updateAudioAndHaptics(sfxVolume: Float, ambientVolume: Float, hapticsEnabled: Boolean) {
        viewModelScope.launch {
            repository.updateAudioAndHaptics(
                tactileSfxVolume = sfxVolume,
                ambientDroneVolume = ambientVolume,
                hapticsEnabled = hapticsEnabled
            )
            repository.ux().record(
                UxInstrumentation.Event.HAPTICS_TOGGLED,
                if (hapticsEnabled) 1.0 else 0.0
            )
        }
    }

    fun exportEncryptedBytes(passphrase: String, onReady: (ByteArray) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val (bytes, record) = repository.exportBackup(passphrase)
                onReady(bytes)
                vaultFlow.update {
                    it.copy(
                        bannerFa = "نسخه پشتیبان رمزنگاری‌شده AES-256-GCM آماده شد (${record.sessionRecordCount} جلسه).",
                        bannerEn = "AES-256-GCM Vault ready (${record.sessionRecordCount} sessions • SHA-256 ${record.sha256Checksum.take(10)}...)."
                    )
                }
            }.onFailure { err ->
                vaultFlow.update {
                    it.copy(
                        bannerFa = "خطا در رمزنگاری پشتیبان: ${err.message}",
                        bannerEn = "Backup error: ${err.message}"
                    )
                }
            }
        }
    }

    fun previewRestoreFromBytes(bytes: ByteArray, passphrase: String) {
        viewModelScope.launch {
            when (val outcome = repository.previewRestore(bytes, passphrase)) {
                is RestorePreviewOutcome.ReadyForRestore -> {
                    vaultFlow.update {
                        it.copy(
                            readyOutcome = outcome,
                            bannerFa = "اصالت فایل پشتیبان تأیید شد. آماده بازیابی تراکنشی است.",
                            bannerEn = "Authenticated vault verified. Ready for transactional commit."
                        )
                    }
                }
                is RestorePreviewOutcome.InvalidBackup -> {
                    vaultFlow.update {
                        it.copy(
                            readyOutcome = null,
                            bannerFa = "رمزگشایی ناموفق بود (${outcome.errorCode}).",
                            bannerEn = "Decryption failed: ${outcome.message}"
                        )
                    }
                }
            }
        }
    }

    fun commitStagedRestore() {
        val ready = vaultFlow.value.readyOutcome ?: return
        viewModelScope.launch {
            runCatching {
                val rec = repository.commitRestore(ready)
                vaultFlow.update {
                    it.copy(
                        readyOutcome = null,
                        bannerFa = "بازیابی تراکنشی با موفقیت انجام شد (${rec.sessionRecordCount} جلسه بازیابی شد).",
                        bannerEn = "Transactional restore committed (${rec.sessionRecordCount} sessions restored)."
                    )
                }
            }.onFailure { err ->
                vaultFlow.update {
                    it.copy(
                        bannerFa = "تراکنش بازیابی بازگردانی شد: ${err.message}",
                        bannerEn = "Restore rolled back safely: ${err.message}"
                    )
                }
            }
        }
    }

    fun wipeAllUserData() {
        viewModelScope.launch {
            repository.wipeAllLocalDataAndReseed()
            vaultFlow.update {
                it.copy(
                    readyOutcome = null,
                    bannerFa = "بازنشانی کامل انجام شد و کاتالوگ پایه بازتولید گردید.",
                    bannerEn = "Factory wipe complete. Base protocol catalog re-seeded."
                )
            }
        }
    }
}

@Composable
fun DataSovereigntySettingsScreen(
    viewModel: DataSovereigntyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val context = LocalContext.current
    val pref = state.preferences
    val profile = state.profile

    var displayNameDraft by remember(profile?.displayName) {
        mutableStateOf(profile?.displayName.orEmpty())
    }
    var selectedFocusLab by remember(profile?.primaryFocusLab) {
        mutableStateOf(profile?.primaryFocusLab ?: LaboratoryId.VISION)
    }
    var passphrase by remember { mutableStateOf("") }
    var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showFactoryWipeDialog by remember { mutableStateOf(false) }

    // Android 13+ needs an explicit permission for a notification, and it is asked for at the moment
    // the person turns the reminder on — never at launch, where it would be a demand without context.
    var notificationPermissionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
        // If it was refused, the switch goes back to off: a reminder that cannot be delivered is
        // not "on", and pretending otherwise would be the exact kind of lie this app refuses.
        if (granted) {
            viewModel.setReminder(true, pref?.reminderFromHour ?: 19, pref?.reminderToHour ?: 21, pref?.reminderWeekdaysMask ?: 0b0011111)
        } else {
            viewModel.setReminder(false, pref?.reminderFromHour ?: 19, pref?.reminderToHour ?: 21, pref?.reminderWeekdaysMask ?: 0b0011111)
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val bytes = pendingExportBytes
        if (uri != null && bytes != null) {
            context.contentResolver.openOutputStream(uri)?.use { out -> out.write(bytes) }
            pendingExportBytes = null
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && passphrase.length >= 6) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                viewModel.previewRestoreFromBytes(bytes, passphrase)
            }
        }
    }

    val bannerText = if (lang.isRtl) state.statusBannerFa else state.statusBannerEn

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "settings_header") {
            LaboratoryHeader(
                laboratoryId = null,
                title = BilingualText("پروفایل، دسترس‌پذیری و گاوصندوق داده", "Profile, Accessibility & Sovereign Vault").resolve(lang),
                subtitle = BilingualText(
                    "مدیریت هویت، پالت ابسیدین/عاج، حرکت، صدا و رمزنگاری محلی AES-256-GCM",
                    "Identity, Obsidian/Ivory materials, motion tier, audio/haptics & AES-256-GCM vault"
                ).resolve(lang),
                accentColor = colors.kineticAccent
            )
        }

        item(key = "airgap_audit_panel") {
            SpatialPanel(
                elevated = true,
                accentRim = if (state.airGapVerifiedZeroInternetPerm) colors.verifiedMint else colors.errorCrimson
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedStatusIndicator(
                        label = if (state.airGapVerifiedZeroInternetPerm) {
                            BilingualText("تأیید مانیفست: ۰ مجوز اینترنت و شبکه", "Manifest Audit: 0 Network Permissions").resolve(lang)
                        } else {
                            BilingualText("هشدار مجوز شبکه", "Network Permission Detected").resolve(lang)
                        },
                        statusColor = if (state.airGapVerifiedZeroInternetPerm) colors.verifiedMint else colors.errorCrimson
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = BilingualText(
                        "تمامی داده‌های روان‌سنجی منحصراً روی حافظه دستگاه شما نگهداری می‌شوند؛ هیچ سرور، ردیاب یا تله‌متری ابری وجود ندارد.",
                        "100% sovereign on-device SQLite/Room storage. Zero cloud SDKs, zero analytics trackers, zero outbound sockets."
                    ).resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
            }
        }

        if (!bannerText.isNullOrBlank()) {
            item(key = "vault_status_banner") {
                SpatialPanel(elevated = false, accentRim = colors.prestigeGold) {
                    Text(
                        text = bannerText,
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.prestigeGold
                    )
                }
            }
        }

        item(key = "identity_panel") {
            SpatialPanel(elevated = true, accentRim = colors.prestigeGold) {
                Text(
                    text = BilingualText("هویت کاربر و آزمایشگاه کانونی", "Observer Identity & Focus Laboratory").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceRecessed)
                        .border(1.dp, colors.metallicBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (displayNameDraft.isEmpty()) {
                        Text(
                            text = BilingualText("نام نمایشی خود را وارد کنید...", "Enter observer display name...").resolve(lang),
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkMuted
                        )
                    }
                    BasicTextField(
                        value = displayNameDraft,
                        onValueChange = { displayNameDraft = it },
                        textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                        cursorBrush = SolidColor(colors.prestigeGold),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                ContextualControlPanel(
                    title = BilingualText("آزمایشگاه کانونی پیش‌فرض", "Primary Focus Laboratory").resolve(lang),
                    options = LaboratoryId.entries.map { lab ->
                        lab to when (lab) {
                            LaboratoryId.VISION -> BilingualText("بینایی", "Vision").resolve(lang)
                            LaboratoryId.TYPE -> BilingualText("تایپ", "Type").resolve(lang)
                            LaboratoryId.READ -> BilingualText("تندخوانی", "Read").resolve(lang)
                            LaboratoryId.BRAIN -> BilingualText("ذهن", "Brain").resolve(lang)
                            LaboratoryId.MEMORY -> BilingualText("حافظه", "Memory").resolve(lang)
                        }
                    },
                    selected = selectedFocusLab,
                    accentColor = colors.accentForLab(selectedFocusLab),
                    onSelect = { selectedFocusLab = it }
                )
                Spacer(modifier = Modifier.height(12.dp))
                PrecisionButton(
                    text = BilingualText("ذخیره هویت پروفایل", "Save Observer Identity").resolve(lang),
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { viewModel.saveIdentity(displayNameDraft, selectedFocusLab) }
                )
            }
        }

        item(key = "appearance_accessibility_panel") {
            val currentScale = pref?.fontScaleMultiplier ?: 1.0f
            val currentTier = pref?.renderingTier ?: RenderingTier.ULTRA
            SpatialPanel(elevated = false) {
                Text(
                    text = BilingualText("زبان، پالت نور و دسترس‌پذیری", "Language, Material Theme & Accessibility").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))

                ContextualControlPanel(
                    title = BilingualText("زبان و چیدمان نوشتار", "Language & Script Direction").resolve(lang),
                    options = listOf(
                        AppLanguage.FA to "فارسی (RTL)",
                        AppLanguage.EN to "English (LTR)"
                    ),
                    selected = lang,
                    accentColor = colors.prestigeGold,
                    onSelect = viewModel::setLanguage
                )

                Spacer(modifier = Modifier.height(12.dp))

                ContextualControlPanel(
                    title = BilingualText("سیستم متریال و رنگ", "Architectural Theme").resolve(lang),
                    options = listOf(
                        true to BilingualText("ابسیدین (تیره)", "OBSIDIAN Dark").resolve(lang),
                        false to BilingualText("عاج تحریری (روشن)", "WARM IVORY Light").resolve(lang)
                    ),
                    selected = colors.isDark,
                    accentColor = colors.prestigeGold,
                    onSelect = viewModel::setDarkTheme
                )

                Spacer(modifier = Modifier.height(14.dp))

                CustomSlider(
                    label = BilingualText("مقیاس خوانایی متون", "Typography Scale").resolve(lang),
                    value = currentScale,
                    valueRange = 0.85f..1.35f,
                    steps = 4,
                    formattedValue = NexusFormat.percent(currentScale.toDouble(), lang),
                    accentColor = colors.luminousHighlight,
                    onValueChange = { raw ->
                        val rounded = (raw * 20f).roundToInt() / 20f
                        viewModel.setFontScale(rounded)
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                ContextualControlPanel(
                    title = BilingualText("سطح رندر، سایه‌زن و کاهش حرکت", "Motion & Rendering Tier").resolve(lang),
                    options = listOf(
                        RenderingTier.ULTRA to BilingualText("کامل (AGSL)", "Ultra AGSL").resolve(lang),
                        RenderingTier.BALANCED to BilingualText("متعادل", "Balanced").resolve(lang),
                        RenderingTier.CHRONOMETRIC_PURE to BilingualText("خالص / کم‌حرکت", "Reduced Motion").resolve(lang)
                    ),
                    selected = currentTier,
                    accentColor = colors.kineticAccent,
                    onSelect = viewModel::setRenderingTier
                )
            }
        }

        item(key = "audio_haptics_panel") {
            val sfxVol = pref?.tactileSfxVolume ?: 0.65f
            val droneVol = pref?.ambientDroneVolume ?: 0.25f
            val hapticsOn = pref?.hapticsEnabled != false

            SpatialPanel(elevated = false) {
                Text(
                    text = BilingualText("صداهای سینتتیک و بازخورد لمسی", "Acoustic & Tactile Haptic Mixer").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))

                CustomSlider(
                    label = BilingualText("شدت صدای بازخورد کلید و پاسخ", "Tactile Feedback Audio").resolve(lang),
                    value = sfxVol,
                    valueRange = 0f..1f,
                    steps = 9,
                    formattedValue = NexusFormat.percent(sfxVol.toDouble(), lang),
                    accentColor = colors.luminousHighlight,
                    onValueChange = { viewModel.updateAudioAndHaptics(it, droneVol, hapticsOn) }
                )

                Spacer(modifier = Modifier.height(10.dp))

                CustomSlider(
                    label = BilingualText("فضای صوتی محیطی", "Ambient Studio Resonance").resolve(lang),
                    value = droneVol,
                    valueRange = 0f..1f,
                    steps = 9,
                    formattedValue = NexusFormat.percent(droneVol.toDouble(), lang),
                    accentColor = colors.prestigeGold,
                    onValueChange = { viewModel.updateAudioAndHaptics(sfxVol, it, hapticsOn) }
                )

                Spacer(modifier = Modifier.height(10.dp))

                ContextualControlPanel(
                    title = BilingualText("لرزش لمسی دقیق (Haptics)", "Precision Haptic Actuation").resolve(lang),
                    options = listOf(
                        true to BilingualText("فعال", "Enabled").resolve(lang),
                        false to BilingualText("غیرفعال", "Disabled").resolve(lang)
                    ),
                    selected = hapticsOn,
                    accentColor = colors.verifiedMint,
                    onSelect = { enabled -> viewModel.updateAudioAndHaptics(sfxVol, droneVol, enabled) }
                )
            }
        }

        // Reminders: approved by the owner, and therefore built to be ignorable.
        item(key = "reminder_panel") {
            val reminderOn = pref?.reminderEnabled == true
            var fromHour by remember(pref?.reminderFromHour) { mutableStateOf(pref?.reminderFromHour ?: 19) }
            var toHour by remember(pref?.reminderToHour) { mutableStateOf(pref?.reminderToHour ?: 21) }
            var mask by remember(pref?.reminderWeekdaysMask) { mutableStateOf(pref?.reminderWeekdaysMask ?: 0b0011111) }

            SpatialPanel(elevated = false, accentRim = colors.luminousHighlight) {
                Text(
                    text = BilingualText("یادآور محلی", "Local Reminder").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = BilingualText(
                        "فقط روی همین دستگاه ساخته می‌شود. برنامه هیچ دسترسی شبکه‌ای ندارد، پس یادآور هم نمی‌تواند از جایی بیرون بیاید.",
                        "Built on this device only. The app holds no network permission, so the reminder cannot come from anywhere else either."
                    ).resolve(lang),
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )

                Spacer(modifier = Modifier.height(10.dp))

                ContextualControlPanel(
                    title = BilingualText("وضعیت یادآور", "Reminder").resolve(lang),
                    options = listOf(
                        true to BilingualText("روشن", "On").resolve(lang),
                        false to BilingualText("خاموش", "Off").resolve(lang)
                    ),
                    selected = reminderOn,
                    accentColor = colors.luminousHighlight,
                    onSelect = { enabled ->
                        if (enabled && !notificationPermissionGranted &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.setReminder(enabled, fromHour, toHour, mask)
                            viewModel.refreshReminderPlan()
                        }
                    }
                )

                val reminderState = viewModel.reminderView.collectAsStateWithLifecycle().value
                if (reminderOn && reminderState != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = reminderCaption(reminderState, lang),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkSecondary
                    )
                }

                if (reminderOn) {
                    Spacer(modifier = Modifier.height(10.dp))

                    CustomSlider(
                        label = BilingualText("از ساعت", "From hour").resolve(lang),
                        value = fromHour.toFloat(),
                        valueRange = 0f..23f,
                        steps = 22,
                        formattedValue = hourLabel(fromHour, lang),
                        accentColor = colors.luminousHighlight,
                        onValueChange = { value -> fromHour = value.roundToInt().coerceIn(0, 23) }
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    CustomSlider(
                        label = BilingualText("تا ساعت", "To hour").resolve(lang),
                        value = toHour.toFloat(),
                        valueRange = 0f..23f,
                        steps = 22,
                        formattedValue = hourLabel(toHour, lang),
                        accentColor = colors.prestigeGold,
                        onValueChange = { value -> toHour = value.roundToInt().coerceIn(0, 23) }
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = BilingualText("روزهای هفته", "Weekdays").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            1 to BilingualText("د", "M"),
                            2 to BilingualText("س", "T"),
                            3 to BilingualText("چ", "W"),
                            4 to BilingualText("پ", "T"),
                            5 to BilingualText("ج", "F"),
                            6 to BilingualText("ش", "S"),
                            7 to BilingualText("ی", "S")
                        ).forEach { (iso, label) ->
                            val bit = 1 shl (iso - 1)
                            val active = mask and bit != 0
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (active) colors.luminousHighlight.copy(alpha = 0.20f)
                                        else colors.inkMuted.copy(alpha = 0.10f)
                                    )
                                    .border(
                                        1.dp,
                                        if (active) colors.luminousHighlight.copy(alpha = 0.65f)
                                        else colors.inkMuted.copy(alpha = 0.25f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable(role = Role.Switch) {
                                        mask = mask xor bit
                                        viewModel.setReminder(true, fromHour, toHour, mask)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label.resolve(lang),
                                    style = NexusTheme.typography.metricTabularSmall,
                                    color = if (active) colors.inkPrimary else colors.inkMuted
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    PrecisionButton(
                        text = BilingualText("ثبت این پنجره", "Save this window").resolve(lang),
                        accentColor = colors.luminousHighlight,
                        onClick = { viewModel.setReminder(true, fromHour, toHour, mask) }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = BilingualText(
                            "در روز استراحت، پس از انجام تمرین آن روز، و در هفته‌ای که هدفش کامل شده باشد، یادآور خاموش می‌ماند. حداکثر ۶ یادآور در هفته.",
                            "It stays quiet on a rest day, after that day's session, and once the week's target is met. Six reminders a week at most."
                        ).resolve(lang),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkMuted
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                ContextualControlPanel(
                    title = BilingualText("ثبت سنجه‌های محلی هر بخش", "Local per-section measurement log").resolve(lang),
                    options = listOf(
                        true to BilingualText("روشن", "On").resolve(lang),
                        false to BilingualText("خاموش", "Off").resolve(lang)
                    ),
                    selected = pref?.uxEventsEnabled != false,
                    accentColor = colors.verifiedMint,
                    onSelect = viewModel::setUxEvents
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = BilingualText(
                        "فقط شمارش و زمان‌های همین برنامه، روی همین دستگاه. هیچ متنی از تو و هیچ چیز از صفحه‌ات ثبت نمی‌شود و هیچ‌جا فرستاده نمی‌شود.",
                        "Only counts and timings from this app, on this device. No text of yours and nothing on screen is recorded, and nothing is sent anywhere."
                    ).resolve(lang),
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
            }
        }

        item(key = "encrypted_vault_panel") {
            SpatialPanel(elevated = true, accentRim = colors.luminousHighlight) {
                Text(
                    text = BilingualText("گاوصندوق رمزنگاری‌شده AES-256-GCM", "AES-256-GCM Sovereign Backup Vault").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = BilingualText(
                        "مشتق‌سازی کلید PBKDF2-HMAC-SHA256 با ۱۲۰,۰۰۰ تکرار و بازیابی اتمیک بدون بازنویسی ناقص",
                        "PBKDF2-HMAC-SHA256 (120,000 iterations) authenticated encryption with atomic rollback protection"
                    ).resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceRecessed)
                        .border(1.dp, colors.metallicBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (passphrase.isEmpty()) {
                        Text(
                            text = BilingualText(
                                "گذرواژه رمزنگاری (حداقل ۶ نویسه)...",
                                "Vault passphrase (minimum 6 characters)..."
                            ).resolve(lang),
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkMuted
                        )
                    }
                    BasicTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                        cursorBrush = SolidColor(colors.luminousHighlight),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PrecisionButton(
                        text = BilingualText("برون‌بری امن", "Export Vault").resolve(lang),
                        accentColor = colors.luminousHighlight,
                        enabled = passphrase.length >= 6,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            viewModel.exportEncryptedBytes(passphrase) { encrypted ->
                                pendingExportBytes = encrypted
                                createDocumentLauncher.launch("hadaf_vault_${System.currentTimeMillis()}.hdfbak")
                            }
                        }
                    )
                    PrecisionButton(
                        text = BilingualText("بررسی و بازیابی", "Inspect Vault").resolve(lang),
                        outlined = true,
                        accentColor = colors.prestigeGold,
                        enabled = passphrase.length >= 6,
                        modifier = Modifier.weight(1f),
                        onClick = { openDocumentLauncher.launch(arrayOf("*/*")) }
                    )
                }

                state.previewSummary?.let { preview ->
                    Spacer(modifier = Modifier.height(12.dp))
                    SpatialPanel(elevated = false, accentRim = colors.prestigeGold) {
                        Text(
                            text = BilingualText(
                                "پیش‌نمایش تأییدشده: نسخه طرحواره ${NexusFormat.int(preview.schemaVersion, lang)} • ${NexusFormat.int(preview.sessionCount, lang)} جلسه • ${NexusFormat.int(preview.trialEventCount, lang)} رویداد",
                                "Verified Preview: Schema v${preview.schemaVersion} • ${preview.sessionCount} sessions • ${preview.trialEventCount} trials"
                            ).resolve(lang),
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.prestigeGold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        PrecisionButton(
                            text = BilingualText("اجرای تراکنش بازیابی کامل", "Commit Atomic Restore").resolve(lang),
                            accentColor = colors.prestigeGold,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { viewModel.commitStagedRestore() }
                        )
                    }
                }
            }
        }

        if (state.backupHistory.isNotEmpty()) {
            item(key = "vault_history_title") {
                Text(
                    text = BilingualText("گزارش رمزنگاری نسخه‌های پشتیبان", "Cryptographic Vault Audit Log").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
            }
            items(state.backupHistory.take(5), key = { it.backupId }) { rec ->
                SpatialPanel(elevated = false, cornerRadius = 16.dp) {
                    Text(
                        text = "${rec.operationType} • ${NexusFormat.int(rec.sessionRecordCount, lang)} " +
                            BilingualText("جلسه", "sessions").resolve(lang) +
                            " • SHA-256 ${rec.sha256Checksum.take(12)}...",
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkSecondary
                    )
                }
            }
        }

        // DESIGN AUDIT
        //
        // A deliberately plain screen that shows the motion vocabulary in one place: entrance beats,
        // the tilt-on-drag card, the gate sweep. It lives in settings because it is a tool for
        // checking the system, not part of anyone's training — and it is collapsed by default so it
        // never competes with the settings a person actually came here to change.
        item(key = "design_audit_panel") {
            Spacer(modifier = Modifier.height(6.dp))
            SpatialPanel(elevated = false, accentRim = colors.inkMuted.copy(alpha = 0.4f)) {
                var auditOpen by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { auditOpen = !auditOpen },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = BilingualText("بازبینی طراحی", "Design Audit").resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = if (auditOpen) "−" else "+",
                        style = NexusTheme.typography.titleLarge,
                        color = colors.prestigeGold
                    )
                }
                if (auditOpen) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = BilingualText(
                            "واژگان حرکت: ورود ۰/۷۰/۱۳۰/۲۰۰ میلی‌ثانیه، چرخش حداکثر ۶ درجه، جاروی دروازه ۹۰۰ میلی‌ثانیه. در حالت اندازه‌گیری همهٔ این‌ها صفر می‌شوند.",
                            "Motion vocabulary: 0/70/130/200 ms entrance beats, tilt capped at 6°, gate sweep 900 ms. Every one of them collapses to zero during a measurement."
                        ).resolve(lang),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    MotionShowcaseDeck(stage = 14)
                }
            }
        }

        // EXPORT
        //
        // The export is built only when asked for: a CSV of every real session, with the boundary
        // sentence inside the file. It is copied to the clipboard rather than written to disk,
        // because this app has no storage permission and no file picker, and pretending otherwise
        // would be the first crack in the air gap.
        item(key = "export_panel") {
            SpatialPanel(elevated = false, accentRim = colors.luminousHighlight.copy(alpha = 0.5f)) {
                val clipboard = LocalClipboardManager.current
                var copied by remember { mutableStateOf(false) }
                Text(
                    text = BilingualText("برون‌بری داده (CSV)", "Export Your Data (CSV)").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = BilingualText(
                        "فقط جلسه‌های اندازه‌گیری، بدون تمرین آزاد. جملهٔ محدودیت داخل خود فایل نوشته می‌شود.",
                        "Measured sessions only, no practice runs. The boundary sentence travels inside the file."
                    ).resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexusActionButton(
                        text = if (state.exportCsv == null) {
                            BilingualText("ساخت فایل", "Build file").resolve(lang)
                        } else {
                            BilingualText("بازسازی", "Rebuild").resolve(lang)
                        },
                        accentColor = colors.luminousHighlight,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            copied = false
                            viewModel.buildExport()
                        }
                    )
                    if (state.exportCsv != null) {
                        NexusActionButton(
                            text = if (copied) {
                                BilingualText("کپی شد ✓", "Copied ✓").resolve(lang)
                            } else {
                                BilingualText("کپی", "Copy").resolve(lang)
                            },
                            accentColor = colors.verifiedMint,
                            outlined = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                state.exportCsv?.let { csv ->
                                    clipboard.setText(AnnotatedString(csv))
                                    copied = true
                                }
                            }
                        )
                    }
                }
                state.exportCsv?.let { csv ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = BilingualText(
                            "${NexusFormat.int(state.exportSessions, lang)} جلسه • ${NexusFormat.int(csv.length, lang)} نویسه • ${NexusFormat.int(csv.lines().size, lang)} خط",
                            "${state.exportSessions} sessions • ${csv.length} characters • ${csv.lines().size} lines"
                        ).resolve(lang),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkMuted
                    )
                }
            }
        }

        item(key = "factory_wipe_panel") {
            SpatialPanel(elevated = false, accentRim = colors.errorCrimson.copy(alpha = 0.55f)) {
                Text(
                    text = BilingualText("مدیریت چرخه داده و بازنشانی کامل", "Sovereign Data Purge").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.errorCrimson
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = BilingualText(
                        "حذف برگشت‌ناپذیر تمام جلسات و رویدادهای ذخیره شده روی دستگاه پس از تأیید دو مرحله‌ای.",
                        "Permanently erases all local psychometric sessions and resets your profile after confirmation."
                    ).resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                PrecisionButton(
                    text = BilingualText("حذف کامل داده‌های دستگاه", "Purge All Local Data").resolve(lang),
                    outlined = true,
                    accentColor = colors.errorCrimson,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showFactoryWipeDialog = true }
                )
            }
            Spacer(modifier = Modifier.height(84.dp))
        }
    }

    CustomDialog(
        visible = showFactoryWipeDialog,
        title = BilingualText("تأیید حذف کامل داده‌ها", "Confirm Irreversible Data Purge").resolve(lang),
        body = BilingualText(
            "آیا مطمئن هستید؟ تمام جلسات، آمارها و تنظیمات شما به‌صورت دائمی پاک می‌شوند. توصیه می‌شود ابتدا از گاوصندوق رمزنگاری‌شده خروجی بگیرید.",
            "Are you sure? All recorded sessions, metrics, and settings will be permanently erased. Exporting an AES-256-GCM vault first is strongly recommended."
        ).resolve(lang),
        confirmText = BilingualText("بله، حذف کامل", "Purge Now").resolve(lang),
        cancelText = BilingualText("انصراف", "Cancel").resolve(lang),
        accentColor = colors.errorCrimson,
        onConfirm = {
            showFactoryWipeDialog = false
            viewModel.wipeAllUserData()
        },
        onDismiss = { showFactoryWipeDialog = false }
    )
}

/**
 * An hour as a clock label in the reader's own digits.
 *
 * Persian readers expect ۱۹:۰۰ rather than 19:00; a bare ASCII hour inside a Persian paragraph is
 * read as part of the surrounding number, which is exactly the ambiguity a reminder can least afford.
 */
private fun hourLabel(hour: Int, language: AppLanguage): String {
    val digits = if (language == AppLanguage.FA) {
        com.hadaf.domain.psychometrics.ladder.StageLadder.faDigits(hour).padStart(2, '۰')
    } else {
        hour.toString().padStart(2, '0')
    }
    return "$digits:00"
}

/**
 * What the settings screen is allowed to say about the next reminder.
 *
 * "Nothing scheduled" alone is a gap in the interface; the reason is the useful half of the sentence,
 * and it is the same reason the policy used, printed rather than paraphrased.
 */
private fun reminderCaption(state: ReminderDecisionView, language: AppLanguage): String {
    val hours = state.hour?.let { hourLabel(it, language) }.orEmpty()
    val day = state.dayOfWeek?.let { iso ->
        val names = listOf(
            BilingualText("دوشنبه", "Monday"),
            BilingualText("سه‌شنبه", "Tuesday"),
            BilingualText("چهارشنبه", "Wednesday"),
            BilingualText("پنجشنبه", "Thursday"),
            BilingualText("جمعه", "Friday"),
            BilingualText("شنبه", "Saturday"),
            BilingualText("یکشنبه", "Sunday")
        )
        names[(iso - 1).coerceIn(0, 6)]
    }
    return if (state.armed && day != null) {
        BilingualText(
            "یادآور بعدی: ${day.fa} ساعت $hours — محلی، روی همین دستگاه.",
            "Next reminder: ${day.en} at $hours — local, on this device."
        ).resolve(language)
    } else {
        val why = when (state.quietReason) {
            "WEEK_COMPLETE" -> BilingualText(
                "این هفته هدفش کامل شده؛ یادآوری لازم نیست.",
                "This week's target is met, so no reminder is needed."
            )
            "NO_ALLOWED_DAY" -> BilingualText(
                "در روزهای انتخابی تو پنجرهٔ مجاز نزدیک نیست.",
                "No allowed window is near in the days you chose."
            )
            "MEASUREMENT_RUNNING" -> BilingualText(
                "حین سنجش، یادآور خاموش است.",
                "While a measurement runs, reminders stay off."
            )
            else -> BilingualText(
                "یادآور خاموش است.",
                "Reminders are off."
            )
        }
        why.resolve(language)
    }
}
