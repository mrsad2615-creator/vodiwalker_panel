package com.dynova.presentation

import android.animation.ValueAnimator
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.*
import com.dynova.domain.model.DynovaSettings
import kotlinx.coroutines.launch

private fun lunaPalette(scene: Int): List<Color> = when (scene) {
    1 -> listOf(Color(0xff18040d), Color(0xff4b0b28), Color(0xff0c0711))
    2 -> listOf(Color(0xff070914), Color(0xff1b1242), Color(0xff080711))
    else -> listOf(Color(0xff090511), Color(0xff35102e), Color(0xff0a0714))
}

/** One user-provided still. Motion here is only a subtle whole-image transform, not frame animation. */
@Composable
private fun LunaArtwork(scene: Int, moving: Boolean, height: Dp) {
    val shift = if (moving) {
        val transition = rememberInfiniteTransition(label = "luna-gentle-motion")
        val value by transition.animateFloat(
            initialValue = -2f, targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "luna-shift"
        )
        value
    } else 0f
    Box(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(lunaPalette(scene))),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.luna_original),
            contentDescription = if (DynovaTheme.isPersian) "تصویر شخصیت لونا" else "Luna character illustration",
            modifier = Modifier.fillMaxHeight().fillMaxWidth().graphicsLayer { translationY = shift },
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
internal fun LunaHomeCard(settings: DynovaSettings, screenOn: Boolean, onOpenStudio: () -> Unit) {
    val fa = DynovaTheme.isPersian
    val motion = settings.lunaMotion && !settings.batterySaverMode &&
        !DynovaTheme.motion.batterySaverActive && screenOn && ValueAnimator.areAnimatorsEnabled()
    GlassCard {
        DynovaText(if (fa) "لونا • همراه شما" else "LUNA • YOUR COMPANION", style = DynovaTheme.typography.title, color = DynovaTheme.colors.textHeadline)
        Spacer(Modifier.height(12.dp))
        if (settings.lunaVisible) {
            LunaArtwork(settings.lunaScene, motion, 300.dp)
            Spacer(Modifier.height(12.dp))
        } else {
            DynovaText(if (fa) "نمایش لونا در خانه خاموش است." else "Luna is hidden on Home.", color = DynovaTheme.colors.textSecondary)
            Spacer(Modifier.height(12.dp))
        }
        GlassButton(text = if (fa) "استودیوی لونا" else "Luna Studio", onClick = onOpenStudio, modifier = Modifier.fillMaxWidth(), icon = DynovaIcons.Appearance)
    }
}

@Composable
internal fun LunaStudioScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val settings by deps.coordinator.settingsRepository.settings.collectAsState()
    val screenOn by deps.coordinator.batteryMonitor.isScreenInteractive.collectAsState()
    val scope = rememberCoroutineScope()
    val fa = DynovaTheme.isPersian
    val motion = settings.lunaMotion && !settings.batterySaverMode &&
        !DynovaTheme.motion.batterySaverActive && screenOn && ValueAnimator.areAnimatorsEnabled()
    DynovaPageColumn(title = if (fa) "استودیوی لونا" else "Luna Studio",
        subtitle = if (fa) "نسخهٔ مقدماتی • تصویر انتخابی شما" else "Preview • Your selected artwork",
        bottomInset = bottomInset, onBack = onBack) {
        item(key = "luna_artwork") {
            GlassCard {
                LunaArtwork(settings.lunaScene, motion, 400.dp)
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "این تصویر اصلی شماست. حرکت فعلی جابه‌جایی ملایم تصویر است، نه انیمیشن فریم‌به‌فریم." else "This is your original artwork. Motion is a gentle image transform, not frame-by-frame animation.",
                    style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
            }
        }
        item(key = "luna_settings") {
            GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Eye, title = if (fa) "نمایش لونا در خانه" else "Show Luna on Home",
                    trailing = { DynovaToggle(settings.lunaVisible) { v -> scope.launch { deps.coordinator.settingsRepository.update { it.copy(lunaVisible = v) } } } })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Appearance, title = if (fa) "حرکت ملایم تصویر" else "Gentle image motion",
                    subtitle = if (fa) "با کاهش حرکت سیستم یا ذخیرهٔ باتری متوقف می‌شود" else "Stops with system reduced motion or battery saver",
                    trailing = { DynovaToggle(settings.lunaMotion) { v -> scope.launch { deps.coordinator.settingsRepository.update { it.copy(lunaMotion = v) } } } })
                DynovaDivider()
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "رنگ محیط" else "Scene color", style = DynovaTheme.typography.title)
                Spacer(Modifier.height(8.dp))
                DynovaSegmentedControl(options = if (fa) listOf("نئونی", "زرشکی", "شب") else listOf("Neon", "Crimson", "Night"),
                    selectedIndex = settings.lunaScene.coerceIn(0, 2), onSelect = { v -> scope.launch { deps.coordinator.settingsRepository.update { it.copy(lunaScene = v) } } })
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "لباس، حالت چهره، پوزهای جداگانه و انیمیشن فریم‌به‌فریم هنوز ساخته نشده‌اند." else "Separate outfits, expressions, poses and frame animation are not available yet.", style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
            }
        }
    }
}
