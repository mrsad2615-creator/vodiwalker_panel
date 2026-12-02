package com.dynova.presentation

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.DynovaSettingRow
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.GlassButton
import com.dynova.designsystem.GlassCard
import com.dynova.domain.model.DynovaSettings
import kotlinx.coroutines.launch

/** A single provided illustration, animated as a gentle whole-image transform, not a frame animation. */
@Composable
private fun LunaPortrait(scene: Int, animated: Boolean, height: Dp) {
    val phase = if (animated) {
        val transition = rememberInfiniteTransition(label = "luna_breathe")
        val value by transition.animateFloat(-1f, 1f,
            infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse), label = "luna_phase")
        value
    } else 0f
    val shades = when (scene) {
        1 -> listOf(Color(0xff321018), Color(0xff09040b), Color.Black)
        2 -> listOf(Color(0xff111b39), Color(0xff080612), Color.Black)
        else -> listOf(Color(0xff321338), Color(0xff0c0615), Color.Black)
    }
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp))
        .background(Brush.verticalGradient(shades)), contentAlignment = Alignment.Center) {
        Image(painter = painterResource(R.drawable.luna_companion),
            contentDescription = if (DynovaTheme.isPersian) "تصویر شخصیت لونا" else "Luna character portrait",
            modifier = Modifier.fillMaxSize().padding(8.dp).graphicsLayer {
                translationY = phase * size.height * 0.004f
                rotationZ = phase * 0.35f
            }, contentScale = ContentScale.Fit)
    }
}

@Composable
internal fun LunaHomeCard(settings: DynovaSettings, screenOn: Boolean, onOpenStudio: () -> Unit) {
    val fa = DynovaTheme.isPersian
    GlassCard {
        DynovaText("LUNA", style = DynovaTheme.typography.title, color = DynovaTheme.colors.textHeadline)
        Spacer(Modifier.height(8.dp))
        if (settings.lunaVisible) {
            LunaPortrait(settings.lunaScene,
                animated = settings.lunaMotion && screenOn && !settings.batterySaverMode &&
                    !DynovaTheme.motion.batterySaverActive && ValueAnimator.areAnimatorsEnabled(), height = 340.dp)
            Spacer(Modifier.height(8.dp))
        }
        DynovaText(if (fa) "تصویر انتخابی شما؛ حرکت ملایم دوبعدی" else "Your selected artwork; subtle 2D motion",
            style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        GlassButton(text = if (fa) "استودیوی لونا" else "Luna studio", onClick = onOpenStudio,
            icon = DynovaIcons.Appearance, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun LunaStudioScreen(deps: DynovaAppDependencies, bottomInset: Dp, onBack: () -> Unit) {
    val settings by deps.coordinator.settingsRepository.settings.collectAsState()
    val screenOn by deps.coordinator.batteryMonitor.isScreenInteractive.collectAsState()
    val scope = rememberCoroutineScope()
    val fa = DynovaTheme.isPersian
    DynovaPageColumn(title = if (fa) "استودیوی لونا" else "Luna Studio",
        subtitle = if (fa) "نمایش و فضای شخصیت" else "Character display and atmosphere",
        bottomInset = bottomInset, onBack = onBack) {
        item(key = "luna_portrait") {
            LunaPortrait(settings.lunaScene,
                settings.lunaMotion && screenOn && !settings.batterySaverMode &&
                    !DynovaTheme.motion.batterySaverActive && ValueAnimator.areAnimatorsEnabled(), 420.dp)
        }
        item(key = "luna_controls") {
            GlassCard {
                DynovaSettingRow(icon = DynovaIcons.Eye,
                    title = if (fa) "نمایش در خانه" else "Show on Home",
                    subtitle = if (fa) "پیش‌نمایش استودیو همیشه نشان داده می‌شود" else "The studio preview remains visible",
                    trailing = { DynovaToggle(checked = settings.lunaVisible, onCheckedChange = { v -> scope.launch {
                        deps.coordinator.settingsRepository.update { it.copy(lunaVisible = v) }
                    } }) })
                DynovaDivider()
                DynovaSettingRow(icon = DynovaIcons.Appearance,
                    title = if (fa) "حرکت ملایم تصویر" else "Subtle image motion",
                    subtitle = if (fa) "حرکت کل تصویر، نه انیمیشن فریم یا رقص" else "Whole-image motion, not frame animation or dancing",
                    trailing = { DynovaToggle(checked = settings.lunaMotion, onCheckedChange = { v -> scope.launch {
                        deps.coordinator.settingsRepository.update { it.copy(lunaMotion = v) }
                    } }) })
                DynovaDivider()
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "رنگ فضای پس‌زمینه" else "Background atmosphere",
                    style = DynovaTheme.typography.body, color = DynovaTheme.colors.textHeadline)
                Spacer(Modifier.height(10.dp))
                DynovaSegmentedControl(options = if (fa) listOf("بنفش", "قرمز", "آبی") else listOf("Violet", "Red", "Blue"),
                    selectedIndex = settings.lunaScene.coerceIn(0, 2), onSelect = { index -> scope.launch {
                        deps.coordinator.settingsRepository.update { it.copy(lunaScene = index) }
                    } })
                Spacer(Modifier.height(12.dp))
                DynovaText(if (fa) "لباس، حالات چهره، حرکت فریم‌به‌فریم و پریست‌های شخصیت هنوز آماده نیستند."
                    else "Outfits, expressions, frame animation and character presets are not available yet.",
                    style = DynovaTheme.typography.label, color = DynovaTheme.colors.textSecondary)
            }
        }
    }
}
