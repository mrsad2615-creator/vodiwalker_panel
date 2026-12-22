package com.dynova.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/**
 * Graphite set used by Home, Activity Hub and the instrument panels in the approved web version.
 * Dark themes share the literal values; a light theme maps every role onto its own surfaces.
 */
@Immutable
data class DynovaStudioInk(
    val text: Color,
    val textSoft: Color,
    val key: Color,
    val keySelected: Color,
    val keyBorder: Color,
    val keyBorderSelected: Color,
    val panel: Color,
    val panelBorder: Color,
    val field: Color,
    val fieldBorder: Color,
    val scene: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val cardGlow: Color,
    val tileTop: Color,
    val tileBottom: Color,
    val tileIconTop: Color,
    val tileIconBottom: Color,
    val beam: Color,
    val slot: Color
) {
    companion object {
        val Dark = DynovaStudioInk(
            text = Color(0xFFF2F2F2), textSoft = Color(0xFFC4C4C4),
            key = Color(0xFF242424), keySelected = Color(0xFF444444),
            keyBorder = Color.White.copy(alpha = 0.22f), keyBorderSelected = Color(0xFFEEEEEE),
            panel = Color(0xFF161616), panelBorder = Color.White.copy(alpha = 0.17f),
            field = Color(0xFF101010), fieldBorder = Color(0xFF777777),
            scene = Color(0xFF171717),
            cardTop = Color(0xFF282828), cardBottom = Color(0xFF111111), cardGlow = Color(0xFF343434),
            tileTop = Color(0xFF333333), tileBottom = Color(0xFF1B1B1B),
            tileIconTop = Color(0xFF535353), tileIconBottom = Color(0xFF292929),
            beam = Color(0xFF888888), slot = Color(0xFF0D0D0D)
        )

        fun light(c: DynovaColorScheme) = DynovaStudioInk(
            text = c.textHeadline, textSoft = c.textSecondary,
            key = c.surfaceElevated, keySelected = c.bubbleFill,
            keyBorder = c.textHeadline.copy(alpha = 0.22f), keyBorderSelected = c.textHeadline,
            panel = c.surfaceElevated, panelBorder = c.textHeadline.copy(alpha = 0.14f),
            field = c.surfaceBase, fieldBorder = c.textHeadline.copy(alpha = 0.45f),
            scene = c.surfaceElevated,
            cardTop = c.surfaceElevated, cardBottom = c.surfaceBase, cardGlow = c.surfaceElevated,
            tileTop = c.surfaceElevated, tileBottom = c.surfaceBase,
            tileIconTop = c.surfaceElevated, tileIconBottom = c.bubbleFill,
            beam = c.textSecondary, slot = Color(0xFF0D0D0D)
        )
    }
}

/** Active studio set for the current theme. */
val DynovaTheme.ink: DynovaStudioInk
    @Composable get() {
        val c = colors
        return remember(c.mode, c.isLight, c.surfaceElevated) { if (c.isLight) DynovaStudioInk.light(c) else DynovaStudioInk.Dark }
    }
