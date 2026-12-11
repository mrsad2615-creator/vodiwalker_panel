package com.dynova.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.ActivityVisualCategory

/**
 * Surface identity, separate from the optional animated perimeter lights. Palette carries
 * decoration only: critical meaning is also communicated by icon and text.
 */
fun activitySurfacePalette(
    category: ActivityVisualCategory,
    selection: ActivityAccent,
    albumColor: Color? = null,
    lowBattery: Boolean = false
): ConcertPalette {
    val s = DynovaIslandSignals
    val auto = when (category) {
        ActivityVisualCategory.MUSIC -> {
            val c = albumColor ?: s.Violet
            ConcertPalette(c, lerp(c, s.Rose, .55f), s.Cyan)
        }
        ActivityVisualCategory.CALL -> ConcertPalette(s.Emerald, s.Ice, s.Cyan)
        ActivityVisualCategory.NOTIFICATION -> ConcertPalette(s.Ice, s.Violet, s.Cyan)
        ActivityVisualCategory.BATTERY -> if (lowBattery) ConcertPalette(s.Coral, s.Amber, s.Rose)
            else ConcertPalette(s.Emerald, s.Cyan, s.Amber)
        ActivityVisualCategory.TIMER -> ConcertPalette(s.Amber, s.Coral, s.Rose)
        ActivityVisualCategory.CONNECTIVITY -> ConcertPalette(s.Cyan, s.Ice, s.Violet)
        ActivityVisualCategory.VOLUME -> ConcertPalette(s.Ice, s.Indigo, s.Violet)
        ActivityVisualCategory.DND -> ConcertPalette(s.Violet, s.Indigo, s.Ice)
        ActivityVisualCategory.RINGER -> ConcertPalette(s.Coral, s.Rose, s.Amber)
        ActivityVisualCategory.FLASHLIGHT -> ConcertPalette(s.Amber, s.Ice, s.Rose)
    }
    return when (selection) {
        ActivityAccent.AUTO -> auto
        ActivityAccent.OCEAN -> ConcertPalette(s.Cyan, s.Indigo, s.Ice)
        ActivityAccent.VIOLET -> ConcertPalette(s.Violet, s.Rose, s.Indigo)
        ActivityAccent.SUNSET -> ConcertPalette(s.Coral, s.Amber, s.Rose)
        ActivityAccent.EMERALD -> ConcertPalette(s.Emerald, s.Cyan, s.Ice)
    }
}
