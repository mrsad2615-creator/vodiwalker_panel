package ir.hadaf.ui.screens

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.BuildInfo
import ir.hadaf.R
import ir.hadaf.data.backup.BackupManager
import ir.hadaf.data.backup.RestoreOutcome
import ir.hadaf.data.backup.RestorePreview
import ir.hadaf.data.crypto.BackupCrypto
import ir.hadaf.di.AppContainer
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.OutlinedTextFieldCompat
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.SecondaryButton
import ir.hadaf.ui.components.SectionHeader
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** The state of the backup screen. */
data class BackupUiState(
    val passphrase: String = "",
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val preview: RestorePreview? = null,
    val pendingUri: Uri? = null,
)

/**
 * Creates and restores backups through the Storage Access Framework.
 *
 * HADAF never writes to a path it chose. The user picks the file location in the system picker, so
 * the application needs no storage permission at all. That is the reason the manifest has no
 * READ_EXTERNAL_STORAGE or WRITE_EXTERNAL_STORAGE entry.
 *
 * The passphrase lives in this ViewModel only. It is never written to disk, never logged, and it is
 * cleared from the state as soon as an operation finishes.
 */
class BackupViewModel(
    private val container: AppContainer,
    private val resolver: ContentResolver,
) : ViewModel() {

    private val state = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = state.asStateFlow()

    fun setPassphrase(value: String) {
        state.value = state.value.copy(passphrase = value, error = null)
    }

    fun create(target: Uri) {
        val current = state.value
        val problem = BackupCrypto.passphraseProblem(current.passphrase, "en")
        if (problem != null) {
            state.value = current.copy(error = problem)
            return
        }
        state.value = current.copy(busy = true, message = null, error = null)
        viewModelScope.launch {
            runCatching {
                val bytes = container.backupManager.createBackup(
                    appVersion = BuildInfo.VERSION_NAME,
                    passphrase = current.passphrase.toCharArray(),
                    now = System.currentTimeMillis(),
                )
                resolver.openOutputStream(target)?.use { stream -> stream.write(bytes) }
                    ?: error("The selected file could not be opened for writing.")
            }.onSuccess {
                state.value = BackupUiState(message = "Backup written.")
            }.onFailure { error ->
                state.value = state.value.copy(
                    busy = false,
                    error = error.message ?: "The backup could not be written.",
                )
            }
        }
    }

    /** Reads the header of a selected file so the user can see what it contains. */
    fun preview(source: Uri) {
        state.value = state.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            runCatching {
                val bytes = resolver.openInputStream(source)?.use { it.readBytes() }
                    ?: error("The selected file could not be read.")
                container.backupManager.preview(bytes) to bytes
            }.onSuccess { (preview, bytes) ->
                state.value = state.value.copy(
                    busy = false,
                    preview = preview,
                    pendingUri = source,
                    message = if (preview == null) {
                        "This file is not a valid HADAF backup."
                    } else {
                        "The file was read. Type the passphrase, then restore."
                    },
                )
                cachedBytes = bytes
            }.onFailure { error ->
                state.value = state.value.copy(
                    busy = false,
                    error = error.message ?: "The file could not be read.",
                )
            }
        }
    }

    private var cachedBytes: ByteArray? = null

    fun restore() {
        val bytes = cachedBytes
        if (bytes == null) {
            state.value = state.value.copy(error = "Select a backup file first.")
            return
        }
        val passphrase = state.value.passphrase
        state.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            when (val outcome = container.backupManager.restore(bytes, passphrase.toCharArray())) {
                is RestoreOutcome.Restored -> state.value = BackupUiState(
                    message = "Restored ${outcome.importedSessions} sessions. " +
                        "${outcome.skippedDuplicates} duplicates were skipped.",
                )

                is RestoreOutcome.Failed -> state.value = state.value.copy(
                    busy = false,
                    error = outcome.messageEn,
                )
            }
        }
    }

    class Factory(
        private val container: AppContainer,
        private val resolver: ContentResolver,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            BackupViewModel(container, resolver) as T
    }
}

/**
 * The backup screen.
 *
 * A restore is a merge, never a replacement, and the text says so before the user acts.
 */
@Composable
fun BackupScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: BackupViewModel = viewModel(
        key = "backup",
        factory = BackupViewModel.Factory(container, context.contentResolver),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors

    val createLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument(
            "application/octet-stream",
        ),
    ) { uri -> uri?.let(vm::create) }

    val openLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(vm::preview) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.backup_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = stringResource(R.string.backup_passphrase_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
        )

        Spacer(Modifier.height(Spacing.lg))
        OutlinedTextFieldCompat(
            value = state.passphrase,
            onValueChange = vm::setPassphrase,
            label = stringResource(R.string.backup_passphrase),
            singleLine = true,
        )

        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(
            text = stringResource(R.string.backup_create),
            onClick = { createLauncher.launch("hadaf-backup.hdbk") },
            enabled = !state.busy,
        )
        Spacer(Modifier.height(Spacing.sm))
        SecondaryButton(
            text = stringResource(R.string.settings_restore),
            onClick = { openLauncher.launch(arrayOf("*/*")) },
            enabled = !state.busy,
        )

        state.preview?.let { preview ->
            Spacer(Modifier.height(Spacing.lg))
            HadafCard {
                Text(
                    text = stringResource(R.string.restore_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = stringResource(
                        R.string.restore_summary,
                        preview.sessionCount,
                        preview.trialCount,
                        DateFormat.getDateInstance().format(Date(preview.createdAt)),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = stringResource(R.string.restore_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary,
                )
                Spacer(Modifier.height(Spacing.md))
                PrimaryButton(
                    text = stringResource(R.string.restore_confirm),
                    onClick = vm::restore,
                    enabled = !state.busy,
                )
            }
        }

        state.message?.let {
            Spacer(Modifier.height(Spacing.md))
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = colors.success)
        }
        state.error?.let {
            Spacer(Modifier.height(Spacing.md))
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = colors.error)
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = "How the file is protected")
        Text(
            text = "AES-256-GCM with a key derived from your passphrase by PBKDF2-HMAC-SHA256. " +
                "The file carries a checksum of its contents. A damaged file, or a wrong " +
                "passphrase, fails before anything in the database is touched.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(Spacing.xl))
        SecondaryButton(text = stringResource(R.string.action_back), onClick = onBack)
        Spacer(Modifier.height(Spacing.xxl))
    }
}
