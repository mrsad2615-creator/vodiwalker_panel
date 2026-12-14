package com.dynova.presentation

import android.animation.ValueAnimator
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaLunaPalette
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassCard
import com.dynova.domain.engine.LunaDanceEngine
import com.dynova.domain.model.DynovaSettings
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
private fun rememberLunaForeground(): Boolean {
    val owner = LocalLifecycleOwner.current
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return resumed
}

/**
 * LUNA's portrait: the pixel model (`pixel_companion`), never the old illustration.
 *
 * `pixel_companion.png` is one whole-sprite image — the preview's jointed rig layers are not in
 * this repository — so the motion here is the whole-sprite transform driven by [LunaDanceEngine]
 * (the preview's own `ja()` choreography: spring-damped root bounce, sway, torso tilt and squash).
 * This is not frame-by-frame animation and there is no audio analysis; the beat grid comes from
 * the preview's 104 BPM fallback when no tempo is supplied.
 */
/** Loads the pixel sprite as an `ImageBitmap` through the platform resources. */
@Composable
private fun pixelCompanionBitmap(): ImageBitmap {
    val context = LocalContext.current
    return remember {
        val bmp = BitmapFactory.decodeResource(context.resources, R.drawable.pixel_companion)
        bmp.asImageBitmap()
    }
}

@Composable
private fun LunaPortrait(scene: Int, animate: Boolean, height: Dp, bpm: Int? = null) {
    val scenePalette = DynovaLunaPalette.scene(scene)
    val danceEngine = remember { LunaDanceEngine.Engine("SYNTHWAVE", 17, 104) }
    var danceFrame by remember { mutableStateOf<LunaDanceEngine.Frame?>(null) }
    LaunchedEffect(animate) {
        if (!animate) {
            danceEngine.reset()
            danceFrame = null
            return@LaunchedEffect
        }
        var lastNanos = 0L
        var posMs = 0.0
        while (isActive) {
            val now = System.nanoTime()
            val dt = if (lastNanos == 0L) 0.04 else ((now - lastNanos) / 1_000_000_000.0).coerceIn(0.0, 0.1)
            lastNanos = now
            // The portrait has no player clock: advance the visual beat with wall time.
            posMs += dt * 1000.0
            danceFrame = danceEngine.step(
                playing = true,
                animate = true,
                posMs = posMs,
                dtSeconds = dt,
                intensity = 1.0,
                bpm = bpm
            )
            kotlinx.coroutines.delay(40L)
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(scenePalette.top, scenePalette.bottom)))
            .border(1.dp, scenePalette.border, RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val wPx = with(density) { maxWidth.toPx() }
            val hPx = with(density) { maxHeight.toPx() }
            // `painterResource` overload has no filterQuality parameter; the `ImageBitmap` comes from
            // the platform `Bitmap` (nearest-neighbour is the default for a non-scaled bitmap draw,
            // and the 364x1200 sprite is drawn at close to 1:1 on a phone).
            Image(
                bitmap = pixelCompanionBitmap(),
                contentDescription = if (DynovaTheme.isPersian) "شخصیت پیکسلی لونا" else "Luna pixel character",
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.None,
                modifier = Modifier.fillMaxSize().padding(6.dp).graphicsLayer {
                    val p = danceFrame?.pose
                    if (p != null) {
                        // pose units are rig px on the preview's 1200 px-tall canvas.
                        val padPx = with(density) { 12.dp.toPx() }
                        val drawnH = minOf(hPx - padPx, wPx / (364f / 1200f))
                        val unit = (drawnH / 1200f).coerceAtLeast(0.01f)
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        rotationZ = p.torsoRot.toFloat()
                        translationX = p.hipX.toFloat() * unit
                        translationY = (p.rootY + p.airY).toFloat() * unit
                        scaleX = 1f + p.squash.toFloat() * 0.7f
                        scaleY = 1f - p.squash.toFloat()
                    }
                }
            )
        }
    }
}

@Composable
internal fun LunaHomeCard(settings: DynovaSettings, screenOn: Boolean, onOpenStudio: () -> Unit) {
    val fa = DynovaTheme.isPersian
    val foreground = rememberLunaForeground()
    val animate = foreground && screenOn && settings.lunaMotion && !settings.batterySaverMode &&
        !DynovaTheme.motion.batterySaverActive && ValueAnimator.areAnimatorsEnabled()
    GlassCard {
        DynovaText("LUNA", style = DynovaTheme.typography.title, color = DynovaTheme.colors.textHeadline)
        Spacer(Modifier.height(8.dp))
        if (settings.lunaVisible) {
            LunaPortrait(settings.lunaScene, animate, 300.dp)
            Spacer(Modifier.height(12.dp))
        }
        DynovaText(if (fa) "همراه شخصی شما" else "Your personal companion",
            style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
        Spacer(Modifier.height(12.dp))
        GlassButton(text = if (fa) "استودیوی لونا" else "Luna Studio", onClick = onOpenStudio,
            icon = DynovaIcons.Appearance, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun LunaStudioScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val coord = deps.coordinator
    val settings by coord.settingsRepository.settings.collectAsState()
    val screenOn by coord.batteryMonitor.isScreenInteractive.collectAsState()
    val foreground = rememberLunaForeground()
    val fa = DynovaTheme.isPersian
    val scope = rememberCoroutineScope()
    val animate = foreground && screenOn && settings.lunaMotion && !settings.batterySaverMode &&
        !DynovaTheme.motion.batterySaverActive && ValueAnimator.areAnimatorsEnabled()
    DynovaPageColumn(title = if (fa) "استودیوی لونا" else "Luna Studio",
        subtitle = if (fa) "نسخهٔ اولیهٔ شخصیت" else "Character preview · early version",
        bottomInset = bottomInset, onBack = onBack) {
        item(key = "luna_preview") {
            GlassCard {
                LunaPortrait(settings.lunaScene, animate, 380.dp)
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "مدل اصلی لونا پیکسلی است. حرکت فعلی همان رقص اسپرینگِ صحنهٔ پیش‌نمایش است که روی کل تصویر پیکسلی اعمال می‌شود؛ لایه‌های جداگانهٔ ریگ در این مخزن نیستند و انیمیشن فریمی یا تحلیل صدا هم انجام نمی‌شود." else
                    "LUNA's model is the pixel sprite. The current motion is the preview's spring dance applied to the whole pixel image; the separate rig layers are not in this repository, and there is no frame-by-frame animation or audio analysis.",
                    style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
            }
        }
        item(key = "luna_settings") {
            GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Appearance,
                    title = if (fa) "نمایش در خانه" else "Show on Home",
                    subtitle = if (fa) "استودیو همچنان در دسترس است" else "Studio remains available",
                    trailing = { DynovaToggle(settings.lunaVisible, { value -> scope.launch { coord.settingsRepository.update { it.copy(lunaVisible = value) } } }) })
                DynovaSettingRow(icon = DynovaIcons.Sliders,
                    title = if (fa) "حرکت ملایم" else "Subtle motion",
                    subtitle = if (fa) "با کاهش حرکت یا صرفه‌جویی باتری متوقف می‌شود" else "Stops with reduced motion or battery saver",
                    trailing = { DynovaToggle(settings.lunaMotion, { value -> scope.launch { coord.settingsRepository.update { it.copy(lunaMotion = value) } } }) })
                Spacer(Modifier.height(8.dp))
                DynovaText(if (fa) "پس‌زمینهٔ پیش‌نمایش" else "Preview background", style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
                Spacer(Modifier.height(8.dp))
                DynovaSegmentedControl(options = if (fa) listOf("تیره", "قرمز", "بنفش") else listOf("Dark", "Red", "Violet"),
                    selectedIndex = settings.lunaScene.coerceIn(0, 2),
                    onSelect = { value -> scope.launch { coord.settingsRepository.update { it.copy(lunaScene = value) } } })
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "لباس، چهره‌های متنوع، حرکت فریمی و اتصال لونا به جزیره هنوز پیاده‌سازی نشده‌اند." else
                    "Outfits, expressions, frame animation and Luna in the island are not implemented yet.",
                    style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
            }
        }
    }
}
