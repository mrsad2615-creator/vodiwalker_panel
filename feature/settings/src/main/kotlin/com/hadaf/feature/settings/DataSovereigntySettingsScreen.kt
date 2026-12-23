package com.hadaf.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.hadaf.core.database.entity.BackupMetadata
import com.hadaf.core.database.entity.UserPreference
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.core.security.AirGapSecurityAuditor
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.RenderingTier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Immutable
data class SettingsUiState(
    val preferences: UserPreference? = null,
    val backupLogs: List<BackupMetadata> = emptyList(),
    val pendingReadyRestore: RestorePreviewOutcome.ReadyForRestore? = null,
    val statusBanner: String? = null
)

@HiltViewModel
class DataSovereigntySettingsViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    private val localState = MutableStateFlow(SettingsUiState())

    val uiState: StateFlow<SettingsUiState> = combine(
        localState,
        repository.observePrimaryPreferences(),
        repository.observeBackupHistory()
    ) { local, pref, backups ->
        local.copy(
            preferences = pref,
            backupLogs = backups
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { repository.updateLanguage(lang) }
    }

    fun setThemeDark(dark: Boolean) {
        viewModelScope.launch { repository.updateDarkTheme(dark) }
    }

    fun setRenderingTier(tier: RenderingTier) {
        viewModelScope.launch { repository.updateRenderingTier(tier) }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch { repository.updateFontScale(scale) }
    }

    fun updateAudioAndHaptics(soundEnabled: Boolean, hapticsEnabled: Boolean) {
        viewModelScope.launch {
            repository.updateAudioAndHaptics(
                tactileSfxVolume = if (soundEnabled) 0.7f else 0.0f,
                ambientDroneVolume = if (soundEnabled) 0.3f else 0.0f,
                hapticsEnabled = hapticsEnabled
            )
        }
    }

    fun exportBackupToConsumer(passphrase: String, writeBytes: suspend (ByteArray) -> Unit) {
        if (passphrase.length < 8) {
            localState.update { it.copy(statusBanner = "Passphrase must be >= 8 chars / گذرواژه باید حداقل ۸ نویسه باشد") }
            return
        }
        viewModelScope.launch {
            runCatching {
                val (envelope, meta) = repository.exportBackup(passphrase)
                withContext(Dispatchers.IO) { writeBytes(envelope) }
                meta
            }.onSuccess { meta ->
                localState.update {
                    it.copy(statusBanner = "AES-256-GCM Export Verified (${meta.sessionRecordCount} sessions, SHA-256 ${meta.sha256Checksum.take(12)}...)")
                }
            }.onFailure { err ->
                localState.update { it.copy(statusBanner = "Export Error: ${err.message}") }
            }
        }
    }

    fun previewRestoreArchive(passphrase: String, rawBytes: ByteArray) {
        if (passphrase.length < 8) {
            localState.update { it.copy(statusBanner = "Enter passphrase (>= 8 chars) before inspecting archive") }
            return
        }
        viewModelScope.launch {
            when (val outcome = repository.previewRestore(rawBytes, passphrase)) {
                is RestorePreviewOutcome.ReadyForRestore -> {
                    localState.update {
                        it.copy(
                            pendingReadyRestore = outcome,
                            statusBanner = "Archive Authenticated! Review Restore Preview below."
                        )
                    }
                }
                is RestorePreviewOutcome.InvalidBackup -> {
                    localState.update {
                        it.copy(
                            pendingReadyRestore = null,
                            statusBanner = "Rejected (${outcome.errorCode}): ${outcome.message}"
                        )
                    }
                }
            }
        }
    }

    fun commitVerifiedRestore() {
        val ready = localState.value.pendingReadyRestore ?: return
        viewModelScope.launch {
            runCatching {
                repository.commitRestore(ready)
            }.onSuccess { meta ->
                localState.update {
                    it.copy(
                        pendingReadyRestore = null,
                        statusBanner = "Atomic Restore Complete (${meta.sessionRecordCount} sessions restored)"
                    )
                }
            }.onFailure { err ->
                localState.update { it.copy(statusBanner = "Restore Failed: ${err.message}") }
            }
        }
    }

    fun factoryReset() {
        viewModelScope.launch {
            repository.wipeAllLocalDataAndReseed()
            localState.update { it.copy(statusBanner = "Factory Wipe Complete — Clean Seeded State Restored") }
        }
    }
}

@Composable
fun DataSovereigntySettingsScreen(
    viewModel: DataSovereigntySettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val context = LocalContext.current

    val airGapAudit = remember(context) { AirGapSecurityAuditor.auditInstalledContext(context) }
    var vaultPassphrase by remember { mutableStateOf("") }
    var confirmFactoryReset by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToConsumer(vaultPassphrase) { bytes ->
                context.contentResolver.openOutputStream(uri)?.use { out -> out.write(bytes) }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                viewModel.previewRestoreArchive(vaultPassphrase, bytes)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = BilingualText("حاکمیت داده، دسترس‌پذیری و تنظیمات", "Data Sovereignty, Accessibility & Settings").resolve(lang),
            style = NexusTheme.typography.editorialDisplay,
            color = colors.inkPrimary
        )

        // Air-Gap Cryptographic Verification Card
        NexusSpecularCard(
            accentBorderOverride = if (airGapAudit.isFullyCompliant) NexusPalette.LaserMint else colors.errorCrimson
        ) {
            Text(
                text = if (airGapAudit.isFullyCompliant) {
                    BilingualText("تایید قرنطینه آفلاین: بدون مجوز اینترنت (Air-Gapped)", "VERIFIED AIR-GAPPED: Zero Network Permissions").resolve(lang)
                } else {
                    "SECURITY VIOLATION: ${airGapAudit.detectedForbiddenPermissions}"
                },
                style = NexusTheme.typography.titleMedium,
                color = if (airGapAudit.isFullyCompliant) NexusPalette.LaserMint else colors.errorCrimson
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = BilingualText(
                    "۱۰۰٪ داده‌ها به صورت محلی روی دستگاه شما ذخیره می‌شوند؛ هیچ سرور، ردیاب یا تله‌متری ابری وجود ندارد.",
                    "100% of psychometric ledgers reside strictly on-device. Zero cloud SDKs, zero analytics trackers, zero outbound sockets."
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
        }

        state.statusBanner?.let { msg ->
            NexusSpecularCard(accentBorderOverride = colors.prestigeGold) {
                Text(msg, style = NexusTheme.typography.metricTabularSmall, color = colors.prestigeGold)
            }
        }

        // Language & Dual Theme Controls
        NexusSpecularCard {
            Text(BilingualText("زبان و سیستم نوری NEXUS", "Bilingual Script & Lighting Mode").resolve(lang), style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusActionButton(
                    text = "فارسی (RTL)",
                    outlined = lang != AppLanguage.FA,
                    accentColor = colors.kineticAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setLanguage(AppLanguage.FA) }
                )
                NexusActionButton(
                    text = "English (LTR)",
                    outlined = lang != AppLanguage.EN,
                    accentColor = colors.kineticAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setLanguage(AppLanguage.EN) }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val isDark = state.preferences?.darkThemeEnabled ?: true
                NexusActionButton(
                    text = BilingualText("ابسیدین تاریک", "Obsidian Dark").resolve(lang),
                    outlined = !isDark,
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setThemeDark(true) }
                )
                NexusActionButton(
                    text = BilingualText("عاجی روشن", "Ivory Light").resolve(lang),
                    outlined = isDark,
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setThemeDark(false) }
                )
            }
        }

        // Font Scale & Rendering Tier (including CHRONOMETRIC_PURE Reduced Motion)
        NexusSpecularCard {
            Text(BilingualText("مقیاس نوشتار و رده گرافیکی / کاهش حرکت", "Typography Scale & Rendering / Motion Tier").resolve(lang), style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.9f, 1.0f, 1.15f, 1.3f).forEach { scale ->
                    NexusActionButton(
                        text = "${scale}x",
                        outlined = state.preferences?.fontScaleMultiplier != scale,
                        accentColor = colors.kineticAccent,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setFontScale(scale) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RenderingTier.entries.forEach { tier ->
                    NexusActionButton(
                        text = tier.title.resolve(lang),
                        outlined = state.preferences?.renderingTier != tier,
                        accentColor = colors.prestigeGold,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { viewModel.setRenderingTier(tier) }
                    )
                }
            }
        }

        // Synesthetic Audio & Haptic Mixers
        NexusSpecularCard {
            Text(BilingualText("میکسر صوت سنتزی و لرزش لمسی", "Synesthetic Audio & Haptic Mixers").resolve(lang), style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            val soundOn = (state.preferences?.tactileSfxVolume ?: 0.7f) > 0.05f
            val hapticsOn = state.preferences?.hapticsEnabled ?: true
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusActionButton(
                    text = if (soundOn) "Audio: ON" else "Audio: MUTED",
                    outlined = !soundOn,
                    accentColor = NexusPalette.LaserMint,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.updateAudioAndHaptics(!soundOn, hapticsOn) }
                )
                NexusActionButton(
                    text = if (hapticsOn) "Haptics: ON" else "Haptics: OFF",
                    outlined = !hapticsOn,
                    accentColor = NexusPalette.LaserMint,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.updateAudioAndHaptics(soundOn, !hapticsOn) }
                )
            }
        }

        // Encrypted SAF Backup & Transactional Restore Preview
        NexusSpecularCard(accentBorderOverride = colors.prestigeGold) {
            Text(
                text = BilingualText("پشتیبان‌گیری و بازیابی رمزنگاری‌شده (AES-256-GCM)", "Encrypted SAF Vault (AES-256-GCM + PBKDF2 210k)").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.prestigeGold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = BilingualText("گذرواژه رمزنگاری (حداقل ۸ نویسه):", "Vault Passphrase (>= 8 characters):").resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            BasicTextField(
                value = vaultPassphrase,
                onValueChange = { vaultPassphrase = it },
                textStyle = NexusTheme.typography.metricTabularSmall.copy(color = colors.inkPrimary),
                cursorBrush = SolidColor(colors.prestigeGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.prestigeGold.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(12.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusActionButton(
                    text = BilingualText("برون‌ریزی امن", "Export .hdfbak").resolve(lang),
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.weight(1f),
                    onClick = { exportLauncher.launch("hadaf_encrypted_backup.hdfbak") }
                )
                NexusActionButton(
                    text = BilingualText("بازبینی و بازیابی", "Inspect & Restore").resolve(lang),
                    outlined = true,
                    accentColor = NexusPalette.LaserMint,
                    modifier = Modifier.weight(1f),
                    onClick = { importLauncher.launch(arrayOf("*/*")) }
                )
            }

            state.pendingReadyRestore?.let { ready ->
                val s = ready.summary
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "RESTORE PREVIEW: ${s.sessionCount} sessions • ${s.trialEventCount} trial events • Schema v${s.schemaVersion} • SHA-256 ${s.sha256ChecksumHex.take(16)}...",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = NexusPalette.LaserMint
                )
                Spacer(modifier = Modifier.height(6.dp))
                NexusActionButton(
                    text = BilingualText("تایید نهایی و جایگزینی تراکنشی پایگاه داده", "Confirm Atomic Transactional Restore").resolve(lang),
                    accentColor = NexusPalette.LaserMint,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = viewModel::commitVerifiedRestore
                )
            }
        }

        // Irreversible Factory Wipe
        NexusSpecularCard(accentBorderOverride = colors.errorCrimson) {
            Text(
                text = BilingualText("پاک‌سازی کامل و بازگشت به تنظیمات کارخانه", "Irreversible Local Factory Wipe").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.errorCrimson
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (!confirmFactoryReset) {
                NexusActionButton(
                    text = BilingualText("درخواست حذف کامل تمام داده‌های محلی", "Request Full Local Data Wipe").resolve(lang),
                    outlined = true,
                    accentColor = colors.errorCrimson,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { confirmFactoryReset = true }
                )
            } else {
                NexusActionButton(
                    text = BilingualText("تایید قطعی و غیرقابل‌بازگشت پاک‌سازی", "CONFIRM IRREVERSIBLE WIPE NOW").resolve(lang),
                    accentColor = colors.errorCrimson,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        confirmFactoryReset = false
                        viewModel.factoryReset()
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}
