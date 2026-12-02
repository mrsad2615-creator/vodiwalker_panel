package com.dynova.presentation

import android.animation.ValueAnimator
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

@Composable
private fun LunaPortrait(scene: Int, animate: Boolean, height: Dp) {
    val colors = when (scene) {
        1 -> listOf(Color(0xFF23071B), Color(0xFF08030D))
        2 -> listOf(Color(0xFF140B35), Color(0xFF04030C))
        else -> listOf(Color(0xFF18101B), Color(0xFF030306))
    }
    val scale = if (animate) {
        val transition = rememberInfiniteTransition(label = "lunaPortraitMotion")
        val value by transition.animateFloat(
            initialValue = 1f, targetValue = 1.018f,
            animationSpec = infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "lunaScale"
        )
        value
    } else 1f
    Box(
        modifier = Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(colors))
            .border(1.dp, Color(0x77FF3F91), RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.luna_selected),
            contentDescription = if (DynovaTheme.isPersian) "تصویر شخصیت لونا" else "Luna character illustration",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(6.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        )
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
                DynovaText(if (fa) "تصویر انتخابی شما؛ حرکت فعلی فقط بزرگ‌نمایی ملایم تصویر ثابت است، نه انیمیشن فریمی." else
                    "Your selected image. Current motion is a subtle scale of a static image, not frame animation.",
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
