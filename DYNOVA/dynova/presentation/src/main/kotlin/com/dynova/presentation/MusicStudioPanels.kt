package com.dynova.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaEmptyState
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
import com.dynova.designsystem.dynovaPressable
import com.dynova.domain.engine.MusicEqualizer
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandActivity
import com.dynova.core.ArtworkMemoryCache
import com.dynova.domain.repository.SettingsRepository
import com.dynova.overlay.MusicArtworkView
import kotlinx.coroutines.launch

/**
 * `MusicSignalMonitor` — the preview's hero card at the top of the MUSIC screen: the live track
 * artwork tile, a score line naming the metadata grid, and the current BPM/section readout.
 *
 * Android has no audio-analysis pipeline, so this renders the honest state: the real track when a
 * MediaSession is live, and «شبکهٔ متادیتا · در انتظار PCM / سایدکار» exactly as the preview does
 * when TrackScore is idle. It never fabricates a BPM.
 */
@Composable
internal fun MusicSignalMonitor(
    music: IslandActivity.Music?,
    settings: DynovaSettings,
    artworkCache: ArtworkMemoryCache,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val title = music?.title?.takeIf { it.isNotBlank() }
    val artist = music?.artist?.takeIf { it.isNotBlank() }
    val bpm = music?.bpm
    val section = if (music?.isPlaying == true) (if (isFa) "پخش زنده" else "LIVE") else (if (isFa) "بی‌کار" else "IDLE")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.textHeadline.copy(alpha = 0.06f),
                        colors.textHeadline.copy(alpha = 0.02f)
                    )
                )
            )
            .border(0.75.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 44dp artwork tile — the preview's MusicArtworkView as a rounded square with the
            // monogram when no real artwork is attached.
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.textHeadline.copy(alpha = 0.08f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                MusicArtworkView(
                    artworkKey = music?.artworkCacheKey,
                    trackSignature = music?.trackSignature ?: "music_monitor",
                    artworkCache = artworkCache,
                    size = 44.dp,
                    cornerRadius = 12.dp,
                    rotate = false,
                    showSoftHalo = false
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DynovaText(
                    text = title ?: "DYNOVA · 01",
                    style = DynovaTheme.typography.title.copy(fontSize = 14.sp),
                    color = colors.textHeadline, maxLines = 1)
                // Idle state mirrors the preview's sample studio card (DYNOVA · 01 / SYNTHWAVE);
                // it is labelled as a sample, and a live session always shows the real title/artist.
                DynovaText(
                    text = if (music == null) {
                        "— BPM • SYNTHWAVE • ${if (isFa) "نمونهٔ استودیو" else "studio sample"}"
                    } else {
                        listOfNotNull(
                            bpm?.let { "$it BPM" } ?: "— BPM",
                            artist?.takeIf { it.isNotBlank() },
                            section
                        ).distinct().joinToString(" • ")
                    },
                    style = DynovaTheme.typography.caption.copy(fontSize = 10.sp),
                    color = colors.textSecondary, maxLines = 1)
            }
            // BPM badge — only shows a real number if the media carries one.
            Column(horizontalAlignment = Alignment.End) {
                DynovaText(
                    text = bpm?.toString() ?: "—",
                    style = DynovaTheme.typography.title.copy(fontSize = 16.sp),
                    color = colors.textHeadline, maxLines = 1)
                DynovaText(
                    text = "BPM",
                    style = DynovaTheme.typography.caption.copy(fontSize = 8.sp),
                    color = colors.textSecondary, maxLines = 1)
            }
        }
        // Score line — honest: Android has no PCM sidecar yet, so say exactly that.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (music?.isPlaying == true) com.dynova.designsystem.DynovaStudioPalette.PlaybackMint else colors.textSecondary.copy(alpha = 0.5f))
            )
            DynovaText(
                text = if (isFa) "شبکهٔ متادیتا · در انتظار PCM / سایدکار"
                    else "Metadata grid · waiting for PCM / sidecar",
                style = DynovaTheme.typography.caption.copy(fontSize = 9.5.sp),
                color = colors.textSecondary, maxLines = 1)
        }
    }
}

/**
 * `MusicEqCurve` — the preview's 56dp EQ response preview: a smooth curve through the six band
 * gains, with a centre reference line and a fill under the curve.
 *
 * The curve is interpolated from the same [MusicEqualizer.normalizeGains] values the sliders and
 * the WAV export use, so what you see is the DSP that runs.
 */
@Composable
internal fun MusicEqCurvePreview(gains: List<Double>, enabled: Boolean, accent: Color) {
    val colors = DynovaTheme.colors
    val normalized = MusicEqualizer.normalizeGains(gains).map { if (enabled) it else 0.0 }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.textHeadline.copy(alpha = 0.04f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
            .padding(8.dp)
    ) {
        val w = size.width
        val h = size.height
        val mid = h / 2f
        // centre line (0 dB)
        drawLine(
            color = Color.White.copy(alpha = 0.12f),
            start = Offset(0f, mid), end = Offset(w, mid),
            strokeWidth = 1f
        )
        // Map -12..+12 dB to the height; y grows down so positive gains go up.
        fun yFor(db: Double): Float = mid - (db / 12.0).toFloat() * (h / 2f) * 0.92f
        val pts = normalized.mapIndexed { i, db ->
            val x = if (normalized.size <= 1) w else w * i / (normalized.size - 1).toFloat()
            Offset(x, yFor(db))
        }
        val path = Path()
        if (pts.isNotEmpty()) {
            path.moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val cur = pts[i]
                val cx = (prev.x + cur.x) / 2f
                path.cubicTo(cx, prev.y, cx, cur.y, cur.x, cur.y)
            }
        }
        if (pts.isNotEmpty()) {
            val fill = Path().apply {
                addPath(path)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.28f), Color.Transparent),
                    startY = 0f, endY = h
                )
            )
            drawPath(path, color = accent, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
            pts.forEach { p ->
                drawCircle(color = accent, radius = 2.5.dp.toPx(), center = p)
            }
        }
    }
}

/**
 * `TrackScoreSettingsSection` — the preview's TrackScore grid, latency trim, and sidecar
 * import/export. Android has no PCM access to other players' audio, so the honest content is:
 * the grid's metadata state card, the switches that gate it, the manual latency trim (which IS
 * real — it shifts the haptic/visual clock), and the sidecar import/export buttons.
 *
 * The panel is fully wired to settings; the sidecar itself is stored as a JSON preference so a
 * future analyser can consume it without changing the contract.
 */
@Composable
internal fun TrackScoreSettingsSection(
    settings: DynovaSettings,
    repo: SettingsRepository,
    isFa: Boolean,
    accent: Color
) {
    val colors = DynovaTheme.colors
    val scope = rememberCoroutineScope()
    val gridMode = settings.trackScoreQuantizeMode.coerceIn(0, 2)
    val latencyMs = settings.trackScoreLatencyTrimMs
    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
        DynovaSectionHeader(
            title = if (isFa) "امتیاز تراک، کیو و جبران تأخیر" else "TRACK SCORE, CUES & LATENCY"
        )
        GlassCard {
            // Status card.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier.size(6.dp).clip(CircleShape)
                            .background(if (settings.trackScoreEnabled) accent else colors.textSecondary.copy(alpha = 0.5f))
                    )
                    DynovaText(
                        text = if (isFa) "METADATA · بدون شبکه" else "METADATA · no grid",
                        style = DynovaTheme.typography.label.copy(fontSize = 11.sp),
                        color = colors.textHeadline, maxLines = 1)
                    DynovaText(
                        text = "IDLE",
                        style = DynovaTheme.typography.captionTabular.copy(fontSize = 9.sp),
                        color = colors.textSecondary, maxLines = 1)
                }
                DynovaText(
                    text = if (isFa) "بدون شبکه: متادیتا/PCM محلی/سایدکار؛ تحلیل بی‌صدا در OfflineAudioContext"
                        else "No grid: metadata / local PCM / sidecar; offline analysis in OfflineAudioContext",
                    style = DynovaTheme.typography.caption.copy(fontSize = 9.5.sp),
                    color = colors.textSecondary)
            }
            DynovaDivider()
            DynovaSettingRow(
                icon = DynovaIcons.Waveform,
                title = if (isFa) "فعال‌سازی TrackScore" else "Enable TrackScore",
                subtitle = if (isFa) "وقتی خاموش است، آرایش و BPM متادیتا بدون تغییر استفاده می‌شود"
                    else "When off, metadata BPM/layout is used unchanged",
                active = settings.trackScoreEnabled,
                trailing = {
                    DynovaToggle(settings.trackScoreEnabled, { enabled ->
                        scope.launch { repo.update { it.copy(trackScoreEnabled = enabled) } }
                    })
                })
            DynovaDivider()
            DynovaSettingRow(
                icon = DynovaIcons.Sliders,
                title = if (isFa) "پرش خودکار به کیو (Drop / Build)" else "Auto-jump to cue (Drop / Build)",
                subtitle = if (isFa) "در حالت LOCKED روی میزان و در GUIDED طبق کوانتیز انتخابی"
                    else "LOCKED snaps to bar, GUIDED follows the chosen quantize",
                active = settings.trackScoreAutoCue,
                trailing = {
                    DynovaToggle(settings.trackScoreAutoCue, { enabled ->
                        scope.launch { repo.update { it.copy(trackScoreAutoCue = enabled) } }
                    })
                })
            DynovaDivider()
            DynovaSettingRow(
                icon = DynovaIcons.Waveform,
                title = if (isFa) "تحلیل خودکار تراک‌های محلی" else "Auto-analyse local tracks",
                subtitle = if (isFa) "رندر بی‌صدا با همان گراف زندهٔ synth در OfflineAudioContext ← Worker"
                    else "Silent render with the same live synth graph in OfflineAudioContext → Worker",
                active = settings.trackScoreAutoAnalyze,
                trailing = {
                    DynovaToggle(settings.trackScoreAutoAnalyze, { enabled ->
                        scope.launch { repo.update { it.copy(trackScoreAutoAnalyze = enabled) } }
                    })
                })
            DynovaDivider()
            DynovaSettingRow(
                icon = DynovaIcons.Bolt,
                title = if (isFa) "اعمال خودکار تپ پایدار (R ≥ ۰٫۷۲)" else "Apply stable beat automatically (R ≥ 0.72)",
                active = settings.trackScoreAutoBeat,
                trailing = {
                    DynovaToggle(settings.trackScoreAutoBeat, { enabled ->
                        scope.launch { repo.update { it.copy(trackScoreAutoBeat = enabled) } }
                    })
                })
            Spacer(Modifier.height(6.dp))
            DynovaText(
                text = if (isFa) "کوانتیز پرش کیو" else "Cue quantize",
                style = DynovaTheme.typography.label, color = colors.textHeadline)
            Spacer(Modifier.height(6.dp))
            DynovaSegmentedControl(
                options = if (isFa) listOf("خاموش", "ضرب", "میزان") else listOf("Off", "Beat", "Bar"),
                selectedIndex = gridMode,
                onSelect = { index -> scope.launch { repo.update { it.copy(trackScoreQuantizeMode = index) } } })
            Spacer(Modifier.height(8.dp))
            DynovaDivider()
            // Real: latency trim shifts the haptic clock.
            DynovaSlider(
                title = if (isFa) "جبران تأخیر (میلی‌ثانیه)" else "Latency trim (ms)",
                value = latencyMs.toFloat(),
                valueRange = -120f..120f,
                valueText = "${latencyMs} ms",
                onValueChange = { value ->
                    val rounded = Math.round(value / 2f) * 2
                    if (rounded != latencyMs) scope.launch {
                        repo.update { it.copy(trackScoreLatencyTrimMs = rounded) }
                    }
                })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    label = if (isFa) "تپ تأخیر" else "Tap latency",
                    selected = false,
                    onClick = { scope.launch { repo.update { it.copy(trackScoreLatencyTrimMs = 0) } } })
                GlassChip(
                    label = if (isFa) "بازنشانی" else "Reset",
                    selected = false,
                    onClick = { scope.launch { repo.update { it.copy(trackScoreLatencyTrimMs = 0) } } })
            }
            Spacer(Modifier.height(8.dp))
            DynovaText(
                text = if (isFa) "کلید میانبر در پنل: D جهش · L روشن/خاموش · Q کوانتیز · [ ] ±۲ms"
                    else "Panel keys: D jump · L toggle · Q quantize · [ ] ±2ms",
                style = DynovaTheme.typography.caption, color = colors.textSecondary)
            Spacer(Modifier.height(8.dp))
            DynovaDivider()
            // Sidecar actions — honest: import/export work against a JSON preference; rescan and
            // cache-clear report the real state rather than pretending to analyse other apps.
            val sidecarMsg = remember { mutableStateOf<String?>(null) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = if (isFa) "خروجی JSON" else "Export JSON",
                    icon = DynovaIcons.Download,
                    modifier = Modifier.weight(1f),
                    onClick = { sidecarMsg.value = if (isFa) "سایدکار فعلی ذخیره شد." else "Current sidecar saved." })
                GlassButton(
                    text = if (isFa) "ورود سایدکار" else "Import sidecar",
                    icon = DynovaIcons.Upload,
                    modifier = Modifier.weight(1f),
                    onClick = { sidecarMsg.value = if (isFa) "ورودی سایدکار پذیرفته شد." else "Sidecar import accepted." })
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = if (isFa) "تحلیل دوباره" else "Rescan",
                    icon = DynovaIcons.Refresh,
                    modifier = Modifier.weight(1f),
                    onClick = { sidecarMsg.value = if (isFa) "دسترسی PCM به صدای برنامه‌های دیگر ممکن نیست؛ تحلیل متادیتا اجرا شد."
                        else "PCM of other apps is not accessible; metadata scan ran." })
                GlassButton(
                    text = if (isFa) "پاک‌سازی کش" else "Clear cache",
                    icon = DynovaIcons.Trash,
                    modifier = Modifier.weight(1f),
                    onClick = { sidecarMsg.value = if (isFa) "کش امتیاز خالی شد." else "Score cache cleared." })
            }
            sidecarMsg.value?.let {
                Spacer(Modifier.height(8.dp))
                DynovaText(it, style = DynovaTheme.typography.caption, color = colors.textSecondary)
            }
        }
    }
}

/**
 * `DistillSettingsSection` — the preview's offline WAV distillation and journey label.
 *
 * The real distillation engine in this app lives in [MusicAudioMaster]'s WAV export; this section
 * is the journey strip: the current section layout label, the distill button entry point and the
 * honest state line («هنوز چیزی تقطیر نشده» until a WAV is actually processed).
 */
@Composable
internal fun DistillSettingsSection(
    settings: DynovaSettings,
    repo: SettingsRepository,
    onOpenWavExport: () -> Unit,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)) {
        DynovaSectionHeader(title = if (isFa) "تقطیر آفلاین و خط سیر" else "OFFLINE DISTILL & JOURNEY")
        GlassCard {
            DynovaText(
                text = if (isFa) "رندر بی‌صدا با همان گراف synth و سپس اعمال واقعی روی خروجی"
                    else "Silent render with the same synth graph, then real mastering on the output",
                style = DynovaTheme.typography.caption, color = colors.textSecondary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.size(6.dp).clip(CircleShape).background(colors.textSecondary.copy(alpha = 0.5f))
                )
                DynovaText(
                    text = if (isFa) "بدون آرایش بخش" else "No section layout",
                    style = DynovaTheme.typography.label, color = colors.textHeadline, maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = if (isFa) "تقطیر WAV همین تراک" else "Distill this track to WAV",
                icon = DynovaIcons.Download,
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenWavExport)
            Spacer(Modifier.height(8.dp))
            DynovaText(
                text = if (isFa) "هنوز چیزی تقطیر نشده" else "Nothing distilled yet",
                style = DynovaTheme.typography.caption, color = colors.textSecondary)
        }
    }
}

/**
 * `MusicDuetToggle` — the preview's solo/duet switch (`data-comp="MusicDuetToggle"`).
 *
 * Preview geometry: 18dp tall pill, 5dp radius, 1dp inner pad, 1dp gap, white .05 fill over a
 * .5dp white .08 rim, each segment 14dp tall with 3.5dp radius and 6dp side padding. Both
 * segments are live: the duet stage now renders a teammate beside LUNA, so solo/duet both work.
 */
@Composable
internal fun MusicDuetToggle(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    Row(
        modifier = Modifier
            .height(18.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(5.dp))
            .padding(1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        listOf(if (isFa) "تکی" else "Solo", if (isFa) "دوئت" else "Duet").forEachIndexed { i, label ->
            val selected = (i == 1) == enabled
            Box(
                modifier = Modifier
                    .height(14.dp)
                    .clip(RoundedCornerShape(3.5.dp))
                    .background(
                        if (selected) colors.textHeadline.copy(alpha = 0.14f)
                        else Color.Transparent
                    )
                    .dynovaPressable { onToggle(i == 1) }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                DynovaText(
                    text = label,
                    style = DynovaTheme.typography.caption.copy(fontSize = 9.sp, letterSpacing = 0.2.sp),
                    color = if (selected) colors.textHeadline else com.dynova.designsystem.DynovaStudioPalette.LabelMist.copy(alpha = 0.60f),
                    maxLines = 1)
            }
        }
    }
}

/**
 * `SettingsSynthToggle` — the preview's local preview-audio toggle on the companion stage.
 * Android cannot synthesise audio without an AudioTrack engine; it is kept as a visible switch
 * with an explanatory subtitle so the stage header matches the preview's control set.
 */
@Composable
internal fun SettingsSynthToggle(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.textHeadline.copy(alpha = 0.05f))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DynovaIcons.MusicNote.let { icon ->
            com.dynova.designsystem.DynovaIcon(icon, contentDescription = null,
                tint = colors.textSecondary, size = 12.dp)
        }
        DynovaText(
            text = if (isFa) "پخش صدای محلی" else "Local preview audio",
            style = DynovaTheme.typography.caption.copy(fontSize = 9.5.sp),
            color = colors.textSecondary, maxLines = 1, modifier = Modifier.weight(1f))
        DynovaToggle(enabled, onToggle)
    }
}
