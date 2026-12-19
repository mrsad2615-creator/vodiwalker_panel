package com.dynova.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaLivePalette
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.visualCategory

/** Real state only: decorative orbit never implies an active event or grants permissions. */
@Composable
internal fun DynovaLiveIdentity(
    activity: IslandActivity?,
    enabled: Boolean,
    attached: Boolean,
    permissionReady: Boolean,
    hidden: Boolean,
    isSample: Boolean,
    animate: Boolean
) {
    val colors = DynovaTheme.colors
    val fa = DynovaTheme.isPersian
    val category = activity?.visualCategory()
    val targetAccent = if (colors.isLight) when (category) {
        ActivityVisualCategory.MUSIC -> DynovaLivePalette.MusicLight
        ActivityVisualCategory.CALL -> DynovaLivePalette.CallLight
        ActivityVisualCategory.NOTIFICATION -> DynovaLivePalette.NoticeLight
        ActivityVisualCategory.BATTERY -> DynovaLivePalette.BatteryLight
        ActivityVisualCategory.TIMER -> DynovaLivePalette.TimerLight
        else -> DynovaLivePalette.DefaultLight
    } else when (category) {
        ActivityVisualCategory.MUSIC -> DynovaLivePalette.MusicDark
        ActivityVisualCategory.CALL -> DynovaLivePalette.CallDark
        ActivityVisualCategory.NOTIFICATION -> DynovaLivePalette.NoticeDark
        ActivityVisualCategory.BATTERY -> DynovaLivePalette.BatteryDark
        ActivityVisualCategory.TIMER -> DynovaLivePalette.TimerDark
        ActivityVisualCategory.VOLUME -> DynovaLivePalette.VolumeDark
        ActivityVisualCategory.DND -> DynovaLivePalette.FocusDark
        ActivityVisualCategory.RINGER -> DynovaLivePalette.RingerDark
        ActivityVisualCategory.FLASHLIGHT -> DynovaLivePalette.TorchDark
        else -> DynovaLivePalette.DefaultDark
    }
    val accent by animateColorAsState(targetAccent,
        animationSpec = if (DynovaTheme.motion.batterySaverActive || !android.animation.ValueAnimator.areAnimatorsEnabled()) snap() else tween(360),
        label = "liveActivityAccent")
    val icon = when (category) {
        ActivityVisualCategory.MUSIC -> DynovaIcons.MusicNote
        ActivityVisualCategory.CALL -> DynovaIcons.Phone
        ActivityVisualCategory.NOTIFICATION -> DynovaIcons.Bell
        ActivityVisualCategory.BATTERY -> DynovaIcons.Battery
        ActivityVisualCategory.TIMER -> DynovaIcons.Timer
        ActivityVisualCategory.CONNECTIVITY -> DynovaIcons.Headphones
        ActivityVisualCategory.VOLUME -> DynovaIcons.Volume
        ActivityVisualCategory.DND -> DynovaIcons.FocusMoon
        ActivityVisualCategory.RINGER -> DynovaIcons.Bell
        ActivityVisualCategory.FLASHLIGHT -> DynovaIcons.Flashlight
        null -> DynovaIcons.Island
    }
    val title = when (category) {
        ActivityVisualCategory.MUSIC -> if (fa) "موسیقی" else "Music"
        ActivityVisualCategory.CALL -> if (fa) "تماس" else "Call"
        ActivityVisualCategory.NOTIFICATION -> if (fa) "اعلان" else "Notification"
        ActivityVisualCategory.BATTERY -> if (fa) "باتری و شارژ" else "Battery & charging"
        ActivityVisualCategory.TIMER -> if (fa) "زمان‌سنج" else "Timer"
        ActivityVisualCategory.CONNECTIVITY -> if (fa) "اتصال" else "Connectivity"
        ActivityVisualCategory.VOLUME -> if (fa) "صدا" else "Volume"
        ActivityVisualCategory.DND -> if (fa) "مزاحم نشوید" else "Do not disturb"
        ActivityVisualCategory.RINGER -> if (fa) "زنگ" else "Ringer"
        ActivityVisualCategory.FLASHLIGHT -> if (fa) "چراغ‌قوه" else "Flashlight"
        null -> if (fa) "جزیرهٔ شما" else "Your island"
    }
    val state = when {
        !permissionReady -> if (fa) "دسترسی نمایش لازم است" else "Display access required"
        !enabled -> if (fa) "جزیره خاموش است" else "Island is off"
        hidden -> if (fa) "جزیره پنهان است" else "Island is hidden"
        !attached -> if (fa) "در انتظار اتصال پنجره" else "Waiting for window"
        isSample -> if (fa) "فعالیت نمونه" else "Sample activity"
        activity != null -> if (fa) "فعالیت جاری" else "Current activity"
        else -> if (fa) "آماده برای فعالیت" else "Ready for activity"
    }
    val phase = if (animate && DynovaTheme.motion.allowAmbientAnimations && android.animation.ValueAnimator.areAnimatorsEnabled()) {
        val transition = rememberInfiniteTransition(label = "liveIdentityOrbit")
        val p by transition.animateFloat(0f, 1f,
            animationSpec = infiniteRepeatable(tween(5400), RepeatMode.Reverse), label = "orbitPhase")
        p
    } else 0.5f
    val bg = if (colors.isLight) DynovaLivePalette.SurfaceLight else DynovaLivePalette.SurfaceDark
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(bg, accent.copy(alpha = if (colors.isLight) .13f else .22f), bg)))
    ) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * (0.80f + phase * .04f), size.height * .45f)
            val radius = size.minDimension * .47f
            drawCircle(accent.copy(alpha = .13f), radius * 1.4f, center)
            drawCircle(accent.copy(alpha = .20f), radius, center, style = Stroke(width = 1.dp.toPx()))
            drawArc(accent.copy(alpha = .45f), startAngle = 205f + phase * 25f, sweepAngle = 82f,
                useCenter = false, topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(17.dp)).background(accent.copy(alpha = .17f)),
                contentAlignment = Alignment.Center) {
                DynovaIcon(icon, contentDescription = null, size = 25.dp, tint = accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DynovaText(if (fa) "دنیای زندهٔ DYNOVA" else "DYNOVA LIVE", style = DynovaTheme.typography.caption, color = accent)
                DynovaText(title, style = DynovaTheme.typography.titleLarge, color = colors.textHeadline, maxLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                    DynovaText(state, style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 2)
                }
            }
        }
    }
}
