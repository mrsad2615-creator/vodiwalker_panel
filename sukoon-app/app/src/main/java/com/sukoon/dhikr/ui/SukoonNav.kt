package com.sukoon.dhikr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukoon.dhikr.core.BeadStyle
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.LocalSukoonSurfaces
import com.sukoon.dhikr.core.MotionLevel
import com.sukoon.dhikr.core.Radius
import com.sukoon.dhikr.core.Spacing
import com.sukoon.dhikr.core.SukoonType
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.ui.components.Hairline
import com.sukoon.dhikr.ui.screens.HistoryScreen
import com.sukoon.dhikr.ui.screens.HomeScreen
import com.sukoon.dhikr.ui.screens.LibraryScreen
import com.sukoon.dhikr.ui.screens.SettingsScreen
import com.sukoon.dhikr.ui.screens.TasbihScreen

enum class SukoonTab(val key: String) {
    HOME("home"), TASBIH("tasbih"), LIBRARY("library"), HISTORY("history"), SETTINGS("settings")
}

/**
 * The complete SUKOON shell: five sections, a custom bottom bar, and the
 * language/RTL context derived from settings. Back handling is provided by
 * MainActivity (tab-aware).
 */
@Composable
fun SukoonRoot(
    appViewModel: AppViewModel,
    tasbihViewModel: TasbihViewModel,
    currentTab: SukoonTab,
    onTabSelected: (SukoonTab) -> Unit,
    onChooseDhikr: () -> Unit,
    onCustomize: () -> Unit,
    onOpenTasbih: (Dhikr) -> Unit,
    onManageGoals: () -> Unit,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    val settings by appViewModel.settings.collectAsState()

    val beadStyle = settings.beadStyle
    val motionLevel = settings.motionLevel

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (currentTab) {
                SukoonTab.HOME -> HomeScreen(
                    appViewModel = appViewModel,
                    onOpenTasbih = onOpenTasbih,
                    onSeeHistory = { onTabSelected(SukoonTab.HISTORY) },
                    onManageGoals = onManageGoals,
                )
                SukoonTab.TASBIH -> TasbihScreen(
                    viewModel = tasbihViewModel,
                    motionLevel = motionLevel,
                    beadStyle = beadStyle,
                    onChooseDhikr = onChooseDhikr,
                    onCustomize = onCustomize,
                )
                SukoonTab.LIBRARY -> LibraryScreen(
                    appViewModel = appViewModel,
                    onOpenTasbih = onOpenTasbih,
                )
                SukoonTab.HISTORY -> HistoryScreen(appViewModel)
                SukoonTab.SETTINGS -> SettingsScreen(appViewModel)
            }
        }

        Hairline()
        SukoonBottomBar(currentTab, onTabSelected)
    }
}

@Composable
private fun SukoonBottomBar(current: SukoonTab, onSelect: (SukoonTab) -> Unit) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current

    Row(
        Modifier
            .fillMaxWidth()
            .background(surfaces.deep)
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SukoonTab.entries.forEach { tab ->
            val selected = tab == current
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Radius.sm))
                    .clickable { onSelect(tab) }
                    .padding(vertical = Spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    TabGlyph(tab, selected)
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    when (tab) {
                        SukoonTab.HOME -> strings.navHome
                        SukoonTab.TASBIH -> strings.navTasbih
                        SukoonTab.LIBRARY -> strings.navLibrary
                        SukoonTab.HISTORY -> strings.navHistory
                        SukoonTab.SETTINGS -> strings.navSettings
                    },
                    color = if (selected) surfaces.accentBright else surfaces.textFaint,
                    fontFamily = SukoonType.Body,
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** Hand-drawn minimal glyphs — custom iconography, no icon library needed. */
@Composable
private fun BoxScope.TabGlyph(tab: SukoonTab, selected: Boolean) {
    val surfaces = LocalSukoonSurfaces.current
    val color = if (selected) surfaces.accentBright else surfaces.textFaint
    androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val s = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        when (tab) {
            SukoonTab.HOME -> {
                // House outline
                drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.15f, h * 0.45f), androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.15f), w * 0.09f, StrokeCap.Round)
                drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.15f), androidx.compose.ui.geometry.Offset(w * 0.85f, h * 0.45f), w * 0.09f, StrokeCap.Round)
                drawRoundRect(
                    color, topLeft = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.42f),
                    size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.42f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.06f), style = s,
                )
            }
            SukoonTab.TASBIH -> {
                // Three beads on an arc
                drawArc(color, 200f, 140f, false, style = s,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.12f),
                    size = androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.76f))
                drawCircle(color, w * 0.10f, androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.62f))
                drawCircle(color, w * 0.13f, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.30f))
                drawCircle(color, w * 0.10f, androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.62f))
            }
            SukoonTab.LIBRARY -> {
                // Open book
                drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.22f), androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.80f), w * 0.08f, StrokeCap.Round)
                drawArc(color, 180f, 90f, false, style = s,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.16f),
                    size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.68f))
            }
            SukoonTab.HISTORY -> {
                // Clock
                drawCircle(color, w * 0.36f, style = s)
                drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.28f), androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.52f), w * 0.08f, StrokeCap.Round)
                drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.52f), androidx.compose.ui.geometry.Offset(w * 0.68f, h * 0.60f), w * 0.08f, StrokeCap.Round)
            }
            SukoonTab.SETTINGS -> {
                // Sliders
                for (i in 0..2) {
                    val y = h * (0.28f + i * 0.22f)
                    drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.15f, y), androidx.compose.ui.geometry.Offset(w * 0.85f, y), w * 0.08f, StrokeCap.Round)
                    val kx = w * (0.35f + i * 0.14f)
                    drawCircle(color.copy(alpha = 0.35f), w * 0.10f, androidx.compose.ui.geometry.Offset(kx, y))
                    drawCircle(color, w * 0.065f, androidx.compose.ui.geometry.Offset(kx, y))
                }
            }
        }
    }
}
