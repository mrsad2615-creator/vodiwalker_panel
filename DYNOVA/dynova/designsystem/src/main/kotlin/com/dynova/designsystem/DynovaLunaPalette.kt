package com.dynova.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Decorative preview-scene tokens for LUNA. Kept in the design system so presentation screens
 * contain no hardcoded hex colours and scene indices stay clamped to known presets.
 */
@Immutable
data class LunaScenePalette(
    val top: Color,
    val bottom: Color,
    val border: Color
)

object DynovaLunaPalette {
    val PortraitBorder = Color(0x77FF3F91)

    val Dark = LunaScenePalette(top = Color(0xFF18101B), bottom = Color(0xFF030306), border = PortraitBorder)
    val Red = LunaScenePalette(top = Color(0xFF23071B), bottom = Color(0xFF08030D), border = PortraitBorder)
    val Violet = LunaScenePalette(top = Color(0xFF140B35), bottom = Color(0xFF04030C), border = PortraitBorder)

    val SceneCount: Int = 3

    fun scene(index: Int): LunaScenePalette = when (index) {
        1 -> Red
        2 -> Violet
        else -> Dark
    }
}
