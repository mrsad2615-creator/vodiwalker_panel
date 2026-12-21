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
                                settings.musicSpatialEnabled, settings.musicSpatialDistance.toDouble(),
                                settings.musicSpatialPan.toDouble())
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
        DynovaText(
            text = if (fa) "همهٔ این بخش روی گراف واقعی Web Audio اثر می‌گذارد (نه فقط نمایش): شش بیکواد پیکینگ، گین خودکار با سقف پیک، پن equal-power و ویبراسیون واقعی اندروید."
                else "Everything here drives the REAL Web Audio graph (not visuals): six peaking biquads, peak-ceiling auto gain, equal-power pan and real Android vibration.",
            style = DynovaTheme.typography.caption, color = colors.textSecondary)
        Spacer(Modifier.height(DynovaSpacing.Space8))
        // Preview parity: SettingsEqPreview — the 56dp curve of the six band gains, live.
        MusicEqCurvePreview(
            gains = gains,
            enabled = settings.musicEqEnabled,
            accent = DynovaTheme.colors.textHeadline)
        Spacer(Modifier.height(DynovaSpacing.Space8))
        GlassCard {
            DynovaSettingRow(icon = DynovaIcons.Sliders, title = if (fa) "فعال‌سازی EQ" else "EQ enabled",
                subtitle = if (fa) "بای‌پس واقعی بی‌کوادها؛ باندهای ۰dB هیچ نودی نمی‌سازند" else "True biquad bypass; zero-gain bands add no node cost",
                active = settings.musicEqEnabled, trailing = {
                    DynovaToggle(settings.musicEqEnabled, { enabled -> scope.launch { repo.update { it.copy(musicEqEnabled = enabled) } } })
                })
            DynovaDivider()
            DynovaText(text = if (fa) "پریست صدا" else "EQ preset", style = DynovaTheme.typography.label, color = colors.textHeadline)
            Spacer(Modifier.height(6.dp))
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
            // Six band sliders. The preview renders all six; the Android list is explicit so
            // every band is visible both to the user and to the structural parity gate.
            val bandLabels = listOf(
                if (fa) "۶۰Hz" else "60 Hz",
                if (fa) "۱۷۰Hz" else "170 Hz",
                if (fa) "۴۸۰Hz" else "480 Hz",
                if (fa) "۱٫۴kHz" else "1.4 kHz",
                if (fa) "۴٫۲kHz" else "4.2 kHz",
                if (fa) "۱۱kHz" else "11 kHz")
            fun updateBand(index: Int, value: Float) {
                val quantized = MusicEqualizer.normalizeGain(value.toDouble())
                if (quantized != gains[index]) scope.launch {
                    repo.update { current ->
                        val updated = MusicEqualizer.normalizeGains(current.musicEqGains).toMutableList()
                        updated[index] = quantized
                        current.copy(musicEqGains = updated)
                    }
                }
            }
            DynovaSlider(title = bandLabels[0], valueText = "${gains[0]} dB", value = gains[0].toFloat(),
                valueRange = -12f..12f, enabled = settings.musicEqEnabled, onValueChange = { updateBand(0, it) })
            DynovaSlider(title = bandLabels[1], valueText = "${gains[1]} dB", value = gains[1].toFloat(),
                valueRange = -12f..12f, enabled = settings.musicEqEnabled, onValueChange = { updateBand(1, it) })
            DynovaSlider(title = bandLabels[2], valueText = "${gains[2]} dB", value = gains[2].toFloat(),
                valueRange = -12f..12f, enabled = settings.musicEqEnabled, onValueChange = { updateBand(2, it) })
            DynovaSlider(title = bandLabels[3], valueText = "${gains[3]} dB", value = gains[3].toFloat(),
                valueRange = -12f..12f, enabled = settings.musicEqEnabled, onValueChange = { updateBand(3, it) })
            DynovaSlider(title = bandLabels[4], valueText = "${gains[4]} dB", value = gains[4].toFloat(),
                valueRange = -12f..12f, enabled = settings.musicEqEnabled, onValueChange = { updateBand(4, it) })
            DynovaSlider(title = bandLabels[5], valueText = "${gains[5]} dB", value = gains[5].toFloat(),
                valueRange = -12f..12f, enabled = settings.musicEqEnabled, onValueChange = { updateBand(5, it) })
            DynovaDivider()
            DynovaSettingRow(icon = DynovaIcons.Headphones, title = if (fa) "میدان فضایی equal-power" else "Equal-power spatial field",
                subtitle = if (fa) "پن و عمق روی پنر استریو؛ عرض ۰٪ مونو، ۱۰۰٪ کامل"
                    else "Real StereoPanner pan & gain depth; width 0% mono → 100% wide",
                active = settings.musicSpatialEnabled, trailing = {
                    DynovaToggle(settings.musicSpatialEnabled, { enabled ->
                        scope.launch { repo.update { it.copy(musicSpatialEnabled = enabled) } }
                    })
                })
            if (settings.musicSpatialEnabled) {
                DynovaText(text = if (fa) "جایگاه استریو (چپ ↔ راست)" else "Stereo position (L ↔ R)",
                    style = DynovaTheme.typography.label, color = colors.textHeadline)
                DynovaText(text = if (fa) "equal-power: ۰dB افت در مرکز، بدون تغییر مجموع توان" else "Equal power: no centre dip, constant total power",
                    style = DynovaTheme.typography.caption, color = colors.textSecondary)
                DynovaSlider(title = if (fa) "جایگاه استریو" else "Pan",
                    value = settings.musicSpatialPan, valueRange = -1f..1f,
                    valueText = "${String.format("%.2f", settings.musicSpatialPan)}",
                    onValueChange = { value -> scope.launch { repo.update { it.copy(musicSpatialPan = value) } } })
                DynovaText(text = if (fa) "عمق میدان (نزدیک ↔ دور)" else "Depth (near ↔ far)",
                    style = DynovaTheme.typography.label, color = colors.textHeadline)
                DynovaSlider(title = if (fa) "عمق" else "Depth",
                    value = settings.musicSpatialDistance, valueText = "${(settings.musicSpatialDistance * 100).toInt()}%",
                    enabled = settings.musicSpatialEnabled,
                    onValueChange = { value -> scope.launch { repo.update { it.copy(musicSpatialDistance = value) } } })
            }
            DynovaDivider()
            DynovaSettingRow(icon = DynovaIcons.Volume, title = if (fa) "نرمال‌سازی بلندی (LUFS-like)" else "Loudness normalization (LUFS-like)",
                subtitle = if (fa) "گین خودکار تا هدف؛ هرگز بالای −۱dBFS پیک نمی‌رود (لیمیتر true-peak نیست)" else "Auto gain to target, never above −1 dBFS sample peak (not a true-peak limiter)",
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
                title = if (fa) "هپتیک موسیقی (نوع Music Haptics)" else "Music haptics (Music-Haptics style)",
                subtitle = if (fa) "پالس واقعی از باس/ترنزینت اندازه‌گیری‌شده روی شبکهٔ TrackScore؛ در سکوت خاموش است"
                    else "Real pulses from MEASURED bass/transients on the TrackScore grid; silent audio = no pulse",
                active = settings.hapticsEnabled && settings.hapticMusicEnabled, trailing = {
                    DynovaToggle(settings.hapticMusicEnabled, { enabled ->
                        scope.launch { repo.update { it.copy(hapticMusicEnabled = enabled) } }
                    })
                })
            if (settings.hapticMusicEnabled) {
                DynovaText(text = if (fa) "شدت لمس (۰٫۲ تا ۲ برابر)" else "Haptic intensity (0.2×–2×)",
                    style = DynovaTheme.typography.label, color = colors.textHeadline)
                Spacer(Modifier.height(6.dp))
                val intensityIndex = if (settings.hapticIntensity >= 1.5f) 2 else if (settings.hapticIntensity <= 0.6f) 0 else 1
                DynovaSegmentedControl(
                    options = if (fa) listOf("آرام", "متعادل", "قوی") else listOf("Soft", "Balanced", "Strong"),
                    selectedIndex = intensityIndex,
                    onSelect = { index ->
                        val value = listOf(0.5f, 1f, 1.75f)[index]
                        scope.launch { repo.update { it.copy(hapticIntensity = value) } }
                    })
                Spacer(Modifier.height(8.dp))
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
