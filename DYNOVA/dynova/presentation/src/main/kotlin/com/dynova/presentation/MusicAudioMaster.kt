package com.dynova.presentation

import android.net.Uri
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaIcons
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
import com.dynova.domain.engine.MusicEqualizer
import com.dynova.domain.engine.MusicLoudness
import com.dynova.media.WavMasteringExport
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** EQ controls from the preview. Offline WAV export is explicitly scoped to a selected file;
 * MediaController cannot access the PCM of unrelated music apps. */
@Composable
internal fun MusicAudioMaster(settings: DynovaSettings, repo: SettingsRepository) {
    val fa = DynovaTheme.isPersian
    val colors = DynovaTheme.colors
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val gains = MusicEqualizer.normalizeGains(settings.musicEqGains)
    val currentPreset = MusicEqualizer.identifyPreset(gains)
    var selectedInput by rememberSaveable { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val outputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { target ->
        val source = selectedInput?.let(Uri::parse)
        if (target != null && source != null && !working) {
            if (target == source) {
                status = if (fa) "فایل خروجی باید با فایل ورودی متفاوت باشد." else "Choose a different output file."
            } else {
                val appliedGains = if (settings.musicEqEnabled) gains else List(6) { 0.0 }
                scope.launch {
                    working = true
                    status = null
                    try {
                        val clipped = withContext(Dispatchers.IO) {
                            val processed = WavMasteringExport.export(resolver, source, target, appliedGains,
                                settings.musicLoudnessNormalize, settings.musicLoudnessTarget,
                                settings.musicSpatialEnabled, settings.musicSpatialDistance.toDouble())
                            processed.clippedSamples
                        }
                        status = if (clipped > 0) {
                            if (fa) "فایل ذخیره شد؛ $clipped نمونه به حد مجاز رسید. برای جلوگیری، شدت باندها را کاهش دهید."
                            else "Saved; $clipped samples clipped. Reduce band gains to avoid clipping."
                        } else if (fa) "فایل پردازش‌شده ذخیره شد." else "Processed file saved."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: IllegalArgumentException) {
                        status = if (fa) "فرمت پشتیبانی نمی‌شود. فایل WAV شانزده‌بیتی تک‌کاناله یا استریو تا ۱۶ مگابایت انتخاب کنید."
                        else "Unsupported format. Choose mono or stereo PCM16 WAV up to 16 MB."
                    } catch (_: Exception) {
                        status = if (fa) "خواندن یا ذخیرهٔ فایل ناموفق بود؛ دسترسی و فضای ذخیره‌سازی را بررسی کنید."
                        else "Could not read or save the file; check access and available storage."
                    } finally {
                        working = false
                    }
                }
            }
        }
    }
    val inputPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // OpenDocument grants can be persisted so a restored selection remains readable.
            // Some document providers only offer a transient grant; export still works while held.
            try { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: SecurityException) { /* The current transient grant may still be valid. */ }
            selectedInput = uri.toString()
            status = if (fa) "فایل انتخاب شد؛ محل ذخیرهٔ خروجی را تعیین کنید." else "File selected; choose where to save the output."
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
        DynovaSectionHeader(title = if (fa) "مستر صدا: EQ، بلندی، هپتیک و میدان فضایی" else "AUDIO MASTER: EQ, LOUDNESS, HAPTICS & SPATIAL")
        GlassCard {
            DynovaSettingRow(icon = DynovaIcons.Sliders, title = if (fa) "اکولایزر شش‌باندی" else "Six-band equalizer",
                subtitle = if (fa) "برای خروجی فایل انتخاب‌شده" else "For the selected file export",
                active = settings.musicEqEnabled, trailing = {
                    DynovaToggle(settings.musicEqEnabled, { enabled -> scope.launch { repo.update { it.copy(musicEqEnabled = enabled) } } })
                })
            DynovaDivider()
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val presets = listOf(MusicEqualizer.Preset.FLAT, MusicEqualizer.Preset.BASS_BOOST,
                    MusicEqualizer.Preset.VOCAL, MusicEqualizer.Preset.CLUB, MusicEqualizer.Preset.LOFI, MusicEqualizer.Preset.NIGHT)
                val labels = if (fa) listOf("مسطح", "باس", "وکال", "کلاب", "لوفای", "شب")
                    else listOf("Flat", "Bass", "Vocal", "Club", "Lo-Fi", "Night")
                presets.forEachIndexed { index, preset ->
                    GlassChip(label = labels[index], selected = currentPreset == preset,
                        onClick = { scope.launch { repo.update { it.copy(musicEqGains = MusicEqualizer.presetGains(preset)) } } })
                }
            }
            Spacer(Modifier.height(8.dp))
            // Band names match the preview's labels exactly ("۶۰Hz".."۱۱kHz"). The old template
            // printed "11.0 kHz" with a bare fraction and left the Persian form reading "۶۰HzHz".
            val bandLabelsFa = listOf("۶۰Hz", "۱۷۰Hz", "۴۸۰Hz", "۱٫۴kHz", "۴٫۲kHz", "۱۱kHz")
            val bandLabelsEn = listOf("60 Hz", "170 Hz", "480 Hz", "1.4 kHz", "4.2 kHz", "11 kHz")
            MusicEqualizer.bands.forEachIndexed { index, band ->
                val label = if (fa) bandLabelsFa.getOrElse(index) { bandLabelsFa.last() }
                    else bandLabelsEn.getOrElse(index) { bandLabelsEn.last() }
                DynovaSlider(title = label, valueText = "${gains[index]} dB", value = gains[index].toFloat(),
                    valueRange = -12f..12f, enabled = settings.musicEqEnabled,
                    onValueChange = { value ->
                        val quantized = MusicEqualizer.normalizeGain(value.toDouble())
                        if (quantized != gains[index]) scope.launch {
                            repo.update { current ->
                                val updated = MusicEqualizer.normalizeGains(current.musicEqGains).toMutableList()
                                updated[index] = quantized
                                current.copy(musicEqGains = updated)
                            }
                        }
                    })
            }
            DynovaDivider()
            DynovaSettingRow(icon = DynovaIcons.Headphones, title = if (fa) "فاصلهٔ فضایی" else "Spatial distance",
                subtitle = if (fa) "کاهش شدت صدا بر اساس فاصله؛ فقط فایل WAV. همسان‌سازی بلندی ممکن است آن را جبران کند."
                    else "Distance attenuation for WAV only; loudness normalization may compensate for it.",
                active = settings.musicSpatialEnabled, trailing = {
                    DynovaToggle(settings.musicSpatialEnabled, { enabled ->
                        scope.launch { repo.update { it.copy(musicSpatialEnabled = enabled) } }
                    })
                })
            DynovaSlider(title = if (fa) "فاصله" else "Distance",
                valueText = "${(settings.musicSpatialDistance * 100).toInt()}%",
                value = settings.musicSpatialDistance, enabled = settings.musicSpatialEnabled,
                onValueChange = { value -> scope.launch { repo.update { it.copy(musicSpatialDistance = value) } } })
            DynovaDivider()
            DynovaSettingRow(icon = DynovaIcons.Volume, title = if (fa) "یکسان‌سازی بلندی" else "Loudness normalization",
                subtitle = if (fa) "برای فایل انتخاب‌شده؛ اندازه‌گیری بلندی و محدودیت اوج نمونه" else "For the chosen file; gated loudness and sample-peak limit",
                active = settings.musicLoudnessNormalize, trailing = {
                    DynovaToggle(settings.musicLoudnessNormalize, { enabled ->
                        scope.launch { repo.update { it.copy(musicLoudnessNormalize = enabled) } }
                    })
                })
            val targets = listOf(MusicLoudness.Target.QUIET, MusicLoudness.Target.STREAMING, MusicLoudness.Target.CLUB)
            DynovaSegmentedControl(options = if (fa) listOf("آرام −۲۰", "استریم −۱۶", "کلاب −۱۱") else listOf("Quiet −20", "Stream −16", "Club −11"),
                selectedIndex = targets.indexOf(settings.musicLoudnessTarget),
                onSelect = { index -> scope.launch { repo.update { it.copy(musicLoudnessTarget = targets[index]) } } })
            Spacer(Modifier.height(8.dp))
            DynovaText(if (fa) "این پردازش فقط روی فایل WAV انتخابی اعمال می‌شود و صدای برنامه‌های دیگر را تغییر نمی‌دهد."
                else "This processes the chosen WAV only; it does not alter other apps' audio.",
                style = DynovaTheme.typography.caption, color = colors.textSecondary)
            Spacer(Modifier.height(8.dp))
            // Haptics for music transport. Honest framing: one click per real action, not
            // beat-synced, because the app does no audio analysis.
            DynovaDivider()
            DynovaSettingRow(icon = DynovaIcons.Vibrate,
                title = if (fa) "هپتیک موسیقی" else "Music haptics",
                subtitle = if (fa) "یک تپ روی هر اقدام واقعی (قبلی، بعدی، پخش/مکث) — نه همگام با ضرب صدا"
                    else "One click per real action (previous, next, play/pause), not beat-synced",
                active = settings.hapticMusicEnabled, trailing = {
                    DynovaToggle(settings.hapticMusicEnabled, { enabled ->
                        scope.launch { repo.update { it.copy(hapticMusicEnabled = enabled) } }
                    })
                })
            if (settings.hapticMusicEnabled) {
                DynovaSlider(title = if (fa) "شدت لمس" else "Haptic strength",
                    value = settings.hapticIntensity, valueRange = 0.2f..2f,
                    valueText = "${String.format("%.1f", settings.hapticIntensity)}×",
                    onValueChange = { value -> scope.launch { repo.update { it.copy(hapticIntensity = value) } } })
                DynovaText(if (fa) "آرام — متعادل — قوی" else "Gentle — Balanced — Strong",
                    style = DynovaTheme.typography.caption, color = colors.textSecondary)
            }
            GlassButton(text = if (fa) "انتخاب فایل WAV" else "Choose WAV file", icon = DynovaIcons.MusicNote,
                modifier = Modifier.fillMaxWidth(), enabled = !working,
                onClick = { inputPicker.launch(arrayOf("audio/wav", "audio/x-wav")) })
            Spacer(Modifier.height(8.dp))
            GlassButton(text = if (working) { if (fa) "در حال پردازش" else "Processing" }
                else { if (fa) "ذخیرهٔ فایل پردازش‌شده" else "Save processed file" },
                icon = DynovaIcons.Download, modifier = Modifier.fillMaxWidth(), enabled = selectedInput != null && !working,
                onClick = { outputPicker.launch("dynova-eq.wav") })
            status?.let {
                Spacer(Modifier.height(8.dp))
                DynovaText(it, style = DynovaTheme.typography.caption, color = colors.textSecondary)
            }
        }
    }
}
