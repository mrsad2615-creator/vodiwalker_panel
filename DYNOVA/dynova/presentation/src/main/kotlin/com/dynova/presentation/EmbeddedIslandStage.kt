package com.dynova.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynova.designsystem.DynovaEllipticalBrush
import com.dynova.designsystem.DynovaPalette
import com.dynova.designsystem.DynovaStudioInk
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.dynovaPressable
import com.dynova.designsystem.ink
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.forIslandRendering
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.IslandCoordinator

/** In-app host of the same native capsule used by the system overlay. No overlay permission needed. */
@Composable
internal fun EmbeddedIslandStage(
    coordinator: IslandCoordinator,
    presentation: IslandPresentation,
    settings: DynovaSettings,
    quickActions: QuickActionState,
    screenInteractive: Boolean
) {
    val rendered = remember(settings) { settings.forIslandRendering() }
    val ink = DynovaTheme.ink
    val shape = RoundedCornerShape(12.dp)
    val well = remember(ink) {
        DynovaEllipticalBrush(0.5f, 0.5f, 0.7f, 0.7f, 0f to ink.beam.copy(alpha = 0.22f), 0.72f to ink.slot, 1f to ink.slot)
    }
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(shape).background(ink.slot).background(well)
            .border(1.dp, Color.White.copy(alpha = 0.094f), shape)
            .testTag("embedded_island_stage"),
        contentAlignment = Alignment.Center
    ) {
        val capsuleWidth = maxWidth.coerceAtMost(380.dp)
        Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            DynovaTheme(settings = rendered, animateThemeTransition = false) {
                DynovaIslandCapsule(presentation = presentation, settings = rendered, coordinator = coordinator,
                    artworkCache = coordinator.artworkCache, quickActionState = quickActions,
                    screenInteractive = screenInteractive, maxAvailableWidth = capsuleWidth,
                    isInlinePreview = true)
            }
        }
    }
}

/** Home's cinematic entry with the approved artwork; the live controls stay in the card below it. */
@Composable
internal fun HomeLaunchStage(
    titanium: Boolean, status: String, isFa: Boolean, visibilityEnabled: Boolean,
    onToggleVisibility: (Boolean) -> Unit, onLaunch: () -> Unit
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val floor = remember { Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color.Transparent, 0.99f to DynovaPalette.Obsidian) }
    val side = remember(rtl) {
        val stops = arrayOf(0f to DynovaPalette.Obsidian.copy(alpha = 0.867f), 0.78f to DynovaPalette.Obsidian.copy(alpha = 0f))
        if (rtl) Brush.horizontalGradient(*stops, startX = Float.POSITIVE_INFINITY, endX = 0f) else Brush.horizontalGradient(*stops)
    }
    val light = DynovaStudioInk.Dark
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(DynovaPalette.Obsidian)) {
        Image(painterResource(R.drawable.dynova_home_silver_flow), contentDescription = null,
            modifier = Modifier.matchParentSize().scale(scaleX = if (rtl) -1f else 1f, scaleY = 1f),
            contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(floor).background(side))
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                DynovaText(if (titanium) "DYNOVA / TITANIUM" else "DYNOVA / STANDARD",
                    style = DynovaTheme.typography.captionTabular.copy(fontFamily = DynovaTheme.typography.primaryFamily,
                        fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Normal),
                    color = light.textSoft)
                DynovaText(if (isFa) "جزیرهٔ زنده" else "Live island",
                    style = DynovaTheme.typography.titleLarge.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold,
                        shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 12f)), color = light.text)
                DynovaText(status, modifier = Modifier.testTag("home_island_status"),
                    style = DynovaTheme.typography.caption.copy(letterSpacing = 0.sp, lineHeight = 18.sp), color = light.textSoft)
                HeroKey(if (isFa) "مرکز فعالیت‌ها" else "Activity hub", onLaunch)
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.2f)))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val visibilityLabel = if (isFa) "نمایش جزیره" else "Island visibility"
                DynovaText(visibilityLabel, modifier = Modifier.weight(1f),
                    style = DynovaTheme.typography.caption.copy(letterSpacing = 0.sp), color = light.text)
                DynovaToggle(visibilityEnabled, onToggleVisibility,
                    modifier = Modifier.semantics { contentDescription = visibilityLabel })
            }
        }
    }
}

/** The hero stays dark in every theme, so its key does too. */
@Composable
private fun HeroKey(text: String, onClick: () -> Unit) {
    val ink = DynovaStudioInk.Dark
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.defaultMinSize(minHeight = 48.dp).clip(shape).background(ink.key).border(1.dp, ink.keyBorder, shape)
        .dynovaPressable(onClick = onClick).padding(horizontal = 11.dp), contentAlignment = Alignment.Center) {
        DynovaText(text, style = DynovaTheme.typography.label.copy(fontWeight = FontWeight.Bold), color = ink.text)
    }
}
