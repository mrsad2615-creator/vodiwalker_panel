package com.dynova.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.forIslandRendering
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.IslandCoordinator
import com.dynova.domain.model.QuickActionState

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
    val backdrop = remember {
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = .35f), Color.Black.copy(alpha = .68f), Color.Black.copy(alpha = .82f)))
    }
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).clip(RoundedCornerShape(18.dp))
            .testTag("embedded_island_stage"),
        contentAlignment = Alignment.Center
    ) {
        val capsuleWidth = maxWidth.coerceAtMost(380.dp)
        Image(painterResource(R.drawable.dynova_home_silver_flow), contentDescription = null,
            modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(backdrop))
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

/** Web Home's cinematic entry, separate from the embedded live controls below it. */
@Composable
internal fun HomeLaunchStage(
    titanium: Boolean, status: String, isFa: Boolean, visibilityEnabled: Boolean,
    onToggleVisibility: (Boolean) -> Unit, onLaunch: () -> Unit
) {
    val shade = remember {
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = .68f), Color.Black.copy(alpha = .37f), Color.Black.copy(alpha = .87f)))
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))) {
        Image(painterResource(R.drawable.dynova_home_silver_flow), contentDescription = null,
            modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(shade))
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
        ) {
            com.dynova.designsystem.DynovaText(if (titanium) "DYNOVA / TITANIUM" else "DYNOVA / STANDARD",
                style = DynovaTheme.typography.caption, color = Color.LightGray)
            com.dynova.designsystem.DynovaText(if (isFa) "جزیرهٔ زنده" else "Live island",
                style = DynovaTheme.typography.titleLarge, color = Color.White)
            com.dynova.designsystem.DynovaText(status, modifier = Modifier.testTag("home_island_status"), style = DynovaTheme.typography.label, color = Color.White)
            com.dynova.designsystem.GlassButton(text = if (isFa) "مرکز فعالیت‌ها" else "Activity hub",
                modifier = Modifier.fillMaxWidth(), primary = true, onClick = onLaunch)
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val visibilityLabel = if (isFa) "نمایش جزیره" else "Island visibility"
                com.dynova.designsystem.DynovaText(visibilityLabel, modifier = Modifier.weight(1f),
                    style = DynovaTheme.typography.label, color = Color.White)
                com.dynova.designsystem.DynovaToggle(visibilityEnabled, onToggleVisibility,
                    modifier = Modifier.semantics { contentDescription = visibilityLabel })
            }
        }
    }
}
